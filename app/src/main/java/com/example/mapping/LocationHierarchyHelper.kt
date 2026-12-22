package com.example.mapping

import com.example.data.local.room.LocationMeasurementEntity
import com.example.data.local.room.SavedLocationEntity

/**
 * Pure helper for building cycle-safe hierarchical location trees (Building -> Floor -> Room),
 * breadcrumb paths, valid parent choices, and ancestor-preserving search filters.
 */
object LocationHierarchyHelper {

    fun buildBreadcrumb(
        location: SavedLocationEntity,
        byId: Map<Long, SavedLocationEntity>
    ): String {
        val parts = mutableListOf<String>()
        val visited = mutableSetOf<Long>()
        var current: SavedLocationEntity? = location
        while (current != null && visited.add(current.id)) {
            parts.add(current.name)
            current = current.parentLocationId?.let { byId[it] }
        }
        return parts.reversed().joinToString(" > ")
    }

    /**
     * Flattens saved locations into an ordered depth-first tree.
     * Any orphaned nodes or cycles are safely promoted to root level so nothing is lost.
     */
    fun buildTree(
        locations: List<SavedLocationEntity>,
        measurements: List<LocationMeasurementEntity> = emptyList(),
        searchQuery: String = "",
        categoryFilter: LocationNodeCategory? = null
    ): List<LocationTreeNode> {
        if (locations.isEmpty()) return emptyList()

        val byId = locations.associateBy { it.id }
        val measByLoc = measurements.filter { it.locationId != null }.groupBy { it.locationId }
        val childrenMap = mutableMapOf<Long?, MutableList<SavedLocationEntity>>()

        locations.forEach { loc ->
            val validParent = loc.parentLocationId?.takeIf { it != loc.id && byId.containsKey(it) }
            childrenMap.getOrPut(validParent) { mutableListOf() }.add(loc)
        }
        childrenMap.values.forEach { list -> list.sortBy { it.name.lowercase() } }

        val fullList = mutableListOf<LocationTreeNode>()
        val visited = mutableSetOf<Long>()

        fun visit(node: SavedLocationEntity, depth: Int) {
            if (!visited.add(node.id)) return
            val nodeMeas = measByLoc[node.id].orEmpty()
            val directChildren = childrenMap[node.id].orEmpty()
            fullList.add(
                LocationTreeNode(
                    location = node,
                    depth = depth,
                    breadcrumb = buildBreadcrumb(node, byId),
                    childCount = directChildren.size,
                    measurementCount = nodeMeas.size,
                    lastMeasuredAt = nodeMeas.maxOfOrNull { it.measurementTimestamp }
                )
            )
            directChildren.forEach { child -> visit(child, depth + 1) }
        }

        childrenMap[null].orEmpty().forEach { root -> visit(root, 0) }
        // Safety sweep for any nodes trapped in a cycle
        locations.sortedBy { it.name.lowercase() }.forEach { loc ->
            if (loc.id !in visited) visit(loc, 0)
        }

        val q = searchQuery.trim().lowercase()
        if (q.isEmpty() && categoryFilter == null) return fullList

        // Preserve ancestors of matching nodes so tree context stays clear
        val matchedIds = locations.filter { loc ->
            val catOk = categoryFilter == null || LocationNodeCategory.fromKey(loc.category) == categoryFilter
            val queryOk = q.isEmpty() ||
                loc.name.lowercase().contains(q) ||
                (loc.description?.lowercase()?.contains(q) == true) ||
                (loc.buildingName?.lowercase()?.contains(q) == true) ||
                (loc.floorName?.lowercase()?.contains(q) == true) ||
                (loc.roomName?.lowercase()?.contains(q) == true)
            catOk && queryOk
        }.map { it.id }.toMutableSet()

        if (matchedIds.isEmpty()) return emptyList()

        val includeIds = mutableSetOf<Long>()
        matchedIds.forEach { id ->
            var cur: SavedLocationEntity? = byId[id]
            val guard = mutableSetOf<Long>()
            while (cur != null && guard.add(cur.id)) {
                includeIds.add(cur.id)
                cur = cur.parentLocationId?.let { byId[it] }
            }
        }

        return fullList.filter { it.location.id in includeIds }
    }

    /**
     * Returns candidate parent locations excluding [editingId] and all its descendants
     * so users cannot create a circular hierarchy.
     */
    fun validParentOptions(
        allLocations: List<SavedLocationEntity>,
        editingId: Long?
    ): List<SavedLocationEntity> {
        if (editingId == null) return allLocations.sortedBy { it.name.lowercase() }
        val forbidden = mutableSetOf(editingId)
        var added = true
        while (added) {
            added = false
            for (loc in allLocations) {
                if (loc.parentLocationId != null && loc.parentLocationId in forbidden && forbidden.add(loc.id)) {
                    added = true
                }
            }
        }
        return allLocations.filter { it.id !in forbidden }.sortedBy { it.name.lowercase() }
    }

    /**
     * Validates that assigning [candidateParentId] to [locationId] will not create a cycle.
     */
    fun isValidParent(
        locationId: Long?,
        candidateParentId: Long?,
        allLocations: List<SavedLocationEntity>
    ): Boolean {
        if (candidateParentId == null) return true
        if (locationId != null && candidateParentId == locationId) return false
        val byId = allLocations.associateBy { it.id }
        if (!byId.containsKey(candidateParentId)) return false
        if (locationId == null) return true

        val visited = mutableSetOf<Long>()
        var current: SavedLocationEntity? = byId[candidateParentId]
        while (current != null && visited.add(current.id)) {
            if (current.id == locationId) return false
            current = current.parentLocationId?.let { byId[it] }
        }
        return true
    }
}
