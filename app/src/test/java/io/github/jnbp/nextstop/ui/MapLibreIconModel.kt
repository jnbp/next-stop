package io.github.jnbp.nextstop.ui

/**
 * rv146: a model of how MapLibre Native 11.8 draws an icon image along one axis, after its
 * getIconQuads (src/mbgl/text/quads.cpp) and its two vertex shaders: where a point of the image
 * lands on the screen, in dp from the symbol's anchor.
 *
 * Each cut of the image has a part in ems (scaled with the fitted box) and a part in pixels
 * (pixelOffset = px / pixelRatio, stored times 16 in the vertex). The plain icon shader
 * (symbol_icon.vertex) divides that by 16 again; the SDF shader (symbol_sdf.vertex) does not,
 * so in an SDF image with stretch zones every fixed part lands 16 times as far off: the cause
 * of the huge green blob of rv137's pulse (an SDF image stretched around the badge text).
 */
internal object MapLibreIconModel {
    private const val BORDER = 1f

    /**
     * Where the image point [x] (pixels from the image's start) lands, in dp, for an image [size]
     * pixels long at [pixelRatio], with the stretch zone [zone] (null: none) and the content box
     * [content] (null: none). With [textFit] the image is fitted to [boxStart]..[boxEnd] (dp);
     * without, it is centred on [offset] (dp).
     */
    fun place(
        x: Float, size: Int, pixelRatio: Float, zone: Pair<Float, Float>?, content: Pair<Float, Float>?,
        textFit: Boolean, sdf: Boolean, boxStart: Float = 0f, boxEnd: Float = 0f, offset: Float = 0f,
    ): Float {
        val pxScale = if (sdf) 16f else 1f
        if (!textFit || zone == null) {
            // One box over the whole image, no pixel offsets (makeBox with the full stretch).
            val start = if (textFit) boxStart else offset - size / pixelRatio / 2f
            val end = if (textFit) boxEnd else offset + size / pixelRatio / 2f
            return start + (end - start) * x / size
        }
        val stretchWidth = zone.second - zone.first
        val fixedWidth = size - stretchWidth
        fun within(from: Float, to: Float) =
            (maxOf(from, minOf(to, zone.second)) - maxOf(from, minOf(to, zone.first)))
        var stretchOffset = 0f
        var stretchContent = stretchWidth
        var fixedOffset = 0f
        var fixedContent = fixedWidth
        if (content != null) {
            stretchOffset = within(0f, content.first)
            stretchContent = within(content.first, content.second)
            fixedOffset = content.first - stretchOffset
            fixedContent = content.second - content.first - stretchContent
        }
        // stretchZonesToCuts: (fixed, stretch) pairs along the image.
        val cuts = listOf(
            -BORDER to 0f,
            zone.first to 0f,
            zone.first to stretchWidth,
            fixedWidth + BORDER to stretchWidth,
        )
        val iconWidth = boxEnd - boxStart
        fun screen(cut: Pair<Float, Float>): Float {
            val em = boxStart + iconWidth * (cut.second - stretchOffset) / stretchContent
            val px = (cut.first - fixedOffset) - fixedContent * cut.second / stretchWidth
            return em + pxScale * px / pixelRatio
        }
        fun texel(cut: Pair<Float, Float>) = cut.first + cut.second
        for (i in 0 until cuts.size - 1) {
            val a = texel(cuts[i])
            val b = texel(cuts[i + 1])
            if (x in a..b && b > a) return screen(cuts[i]) + (screen(cuts[i + 1]) - screen(cuts[i])) * (x - a) / (b - a)
        }
        return if (x < texel(cuts.first())) screen(cuts.first()) else screen(cuts.last())
    }
}
