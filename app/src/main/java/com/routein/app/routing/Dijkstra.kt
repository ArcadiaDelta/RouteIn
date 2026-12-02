package com.routein.app.routing

import java.util.PriorityQueue

/** Hasil pencarian: total biaya (satuan kategori) dan urutan edge. */
data class SearchResult(val cost: Double, val edges: List<Edge>)

/**
 * Dijkstra atas [SearchState] (halte, rute yang dinaiki, area berbayar).
 * Port dari backend/routing/dijkstra.py: seri biaya diputus dengan urutan masuk
 * antrean, sama seperti `itertools.count()` di heapq Python.
 */
object Dijkstra {
    private class Entry(val cost: Double, val order: Long, val state: SearchState)

    fun findPath(graph: SearchGraph, startStop: String, goalStop: String, step: StepFunction): SearchResult? {
        for (stopId in listOf(startStop, goalStop)) {
            require(graph.hasStop(stopId)) { "Halte '$stopId' tidak ada di graf" }
        }

        val start = SearchState(startStop, routeId = null, fareZone = null)
        val bestCost = HashMap<SearchState, Double>()
        val cameFrom = HashMap<SearchState, Pair<SearchState, Edge>>()
        bestCost[start] = 0.0

        var order = 0L
        val queue = PriorityQueue<Entry>(compareBy<Entry> { it.cost }.thenBy { it.order })
        queue.add(Entry(0.0, order++, start))

        while (queue.isNotEmpty()) {
            val entry = queue.poll()!!
            val cost = entry.cost
            val state = entry.state
            if (cost > bestCost.getValue(state)) continue // entri usang

            if (state.stopId == goalStop) return SearchResult(cost, reconstruct(cameFrom, state))

            for (edge in graph.outgoing(state.stopId)) {
                if (!Weights.isEdgeAllowed(state, edge)) continue
                val (stepCost, nextZone) = step.step(state, edge)
                require(stepCost >= 0) { "Biaya negatif pada edge $edge; Dijkstra butuh biaya >= 0" }

                val nextState = SearchState(edge.toStop, edge.routeId, nextZone)
                val newCost = cost + stepCost
                if (newCost < (bestCost[nextState] ?: Double.POSITIVE_INFINITY)) {
                    bestCost[nextState] = newCost
                    cameFrom[nextState] = state to edge
                    queue.add(Entry(newCost, order++, nextState))
                }
            }
        }
        return null
    }

    private fun reconstruct(cameFrom: Map<SearchState, Pair<SearchState, Edge>>, goal: SearchState): List<Edge> {
        val edges = ArrayList<Edge>()
        var state = goal
        while (true) {
            val (previous, edge) = cameFrom[state] ?: break
            edges.add(edge)
            state = previous
        }
        edges.reverse()
        return edges
    }
}
