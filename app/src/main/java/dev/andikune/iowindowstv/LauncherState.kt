package dev.andikune.iowindowstv

internal object LauncherState {
    fun togglePinned(current: Set<String>, packageName: String): Set<String> {
        require(packageName.isNotBlank())
        return LinkedHashSet(current).apply {
            if (!add(packageName)) remove(packageName)
        }
    }

    fun filterLabels(labels: List<String>, query: String): List<String> {
        if (query.isBlank()) return labels
        return labels.filter { it.contains(query.trim(), ignoreCase = true) }
    }

    fun appendRecent(current: Set<String>, packageName: String, limit: Int = 8): Set<String> {
        require(limit > 0)
        require(packageName.isNotBlank())
        return LinkedHashSet(current).apply {
            remove(packageName)
            add(packageName)
            while (size > limit) remove(first())
        }
    }
}
