package org.hamconfig.config

/**
 * Converts decimal latitude/longitude to a Maidenhead grid locator.
 * Supports 4, 6, 8, or 10 character precision.
 */
object MaidenheadLocator {
    val SUPPORTED_PRECISIONS = setOf(4, 6, 8, 10)

    fun fromLatLon(latitude: Double, longitude: Double, precision: Int = 6): String {
        require(latitude >= -90.0 && latitude < 90.0) {
            "Latitude must be in [-90, 90)"
        }
        require(longitude >= -180.0 && longitude < 180.0) {
            "Longitude must be in [-180, 180)"
        }
        require(precision in SUPPORTED_PRECISIONS) {
            "Precision must be 4, 6, 8, or 10"
        }

        var adjLon = longitude + 180.0
        var adjLat = latitude + 90.0

        val grid = StringBuilder(precision)
        val lonField = (adjLon / 20.0).toInt()
        val latField = (adjLat / 10.0).toInt()
        grid.append('A' + lonField)
        grid.append('A' + latField)
        adjLon %= 20.0
        adjLat %= 10.0

        val lonSquare = (adjLon / 2.0).toInt()
        val latSquare = adjLat.toInt()
        grid.append('0' + lonSquare)
        grid.append('0' + latSquare)

        if (precision >= 6) {
            adjLon %= 2.0
            adjLat %= 1.0
            val lonSub = (adjLon * 12.0).toInt()
            val latSub = (adjLat * 24.0).toInt()
            grid.append('a' + lonSub)
            grid.append('a' + latSub)

            if (precision >= 8) {
                var remLon = adjLon * 12.0 - lonSub
                var remLat = adjLat * 24.0 - latSub
                val lonExt = (remLon * 10.0).toInt()
                val latExt = (remLat * 10.0).toInt()
                grid.append('0' + lonExt)
                grid.append('0' + latExt)

                if (precision >= 10) {
                    remLon = remLon * 10.0 - lonExt
                    remLat = remLat * 10.0 - latExt
                    grid.append('a' + (remLon * 24.0).toInt())
                    grid.append('a' + (remLat * 24.0).toInt())
                }
            }
        }
        return grid.toString()
    }
}
