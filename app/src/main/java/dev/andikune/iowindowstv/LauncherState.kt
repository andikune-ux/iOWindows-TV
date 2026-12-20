package dev.andikune.iowindowstv

internal object LauncherState {
    fun responsiveScale(widthDp: Float, heightDp: Float): Float {
        require(widthDp > 0f && heightDp > 0f)
        val raw = minOf(widthDp / 960f, heightDp / 540f)
        return raw.coerceIn(0.8f, 1.25f)
    }

    fun scaledTextSize(sizeSp: Float, scale: Float): Float {
        require(sizeSp >= 0f && scale > 0f)
        return sizeSp * scale
    }

    data class WidgetPosition(val x: Float, val y: Float)
    data class WidgetSize(val width: Int, val height: Int)

    fun clampWidgetPosition(x: Float, y: Float, maxX: Int, maxY: Int): WidgetPosition =
        WidgetPosition(x.coerceIn(0f, maxX.coerceAtLeast(0).toFloat()), y.coerceIn(0f, maxY.coerceAtLeast(0).toFloat()))

    fun resizeWidget(
        width: Int,
        height: Int,
        deltaWidth: Int,
        deltaHeight: Int,
        maxWidth: Int,
        minWidth: Int = 180,
        minHeight: Int = 76,
        maxHeight: Int = 300
    ): WidgetSize {
        val boundedMaxWidth = maxWidth.coerceAtLeast(minWidth)
        return WidgetSize(
            (width + deltaWidth).coerceIn(minWidth, boundedMaxWidth),
            (height + deltaHeight).coerceIn(minHeight, maxHeight.coerceAtLeast(minHeight))
        )
    }

    fun <T> uniqueActivitiesByComponent(items: List<T>, componentKey: (T) -> String): List<T> {
        val seen = LinkedHashSet<String>()
        return items.filter { seen.add(componentKey(it)) }
    }

    fun togglePinned(current: Set<String>, packageName: String): Set<String> {
        require(packageName.isNotBlank())
        return LinkedHashSet(current).apply {
            if (!add(packageName)) remove(packageName)
        }
    }

    fun movePinned(current: Set<String>, packageName: String, offset: Int): Set<String> {
        require(offset == -1 || offset == 1)
        val ordered = current.toMutableList()
        val index = ordered.indexOf(packageName)
        if (index < 0) return LinkedHashSet(current)
        val target = index + offset
        if (target !in ordered.indices) return LinkedHashSet(current)
        val item = ordered.removeAt(index)
        ordered.add(target, item)
        return LinkedHashSet(ordered)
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
