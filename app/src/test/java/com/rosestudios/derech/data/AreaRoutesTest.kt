package com.rosestudios.derech.data

import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class AreaRoutesTest {
    @Test fun tileSquares() {
        // Isle of Wight tiles from the real pack
        assertArrayEquals(doubleArrayOf(-4.0, 50.0, 0.0, 54.0), AreaRoutes.tileBox("0/003/194.gph"), 1e-9)
        assertArrayEquals(doubleArrayOf(-2.0, 50.0, -1.0, 51.0), AreaRoutes.tileBox("1/050/578.gph"), 1e-9)
        assertEquals(0.25, AreaRoutes.tileBox("2/000/768/224.gph")!!.let { it[2] - it[0] }, 1e-9)
    }

    /** Live test: run with DERECH_ROUTES_INDEX=<isle-of-wight-routing-index.json> and DERECH_ROUTES_OUT=<file>. */
    @Test fun downloadsAnArea() {
        val idx = System.getenv("DERECH_ROUTES_INDEX"); val out = System.getenv("DERECH_ROUTES_OUT")
        assumeTrue(idx != null && out != null)
        val o = JSONObject(File(idx!!).readText())
        val box = doubleArrayOf(-1.35, 50.66, -1.25, 50.72)
        val arr = o.getJSONArray("tiles")
        val tiles = (0 until arr.length()).map { arr.getJSONArray(it) }
            .map { AreaRoutes.Tile(it.getString(0), it.getLong(1), it.getLong(2)) }
            .filter { t -> AreaRoutes.tileBox(t.name)!!.let { b -> b[0] < box[2] && box[0] < b[2] && b[1] < box[3] && box[1] < b[3] } }
        val region = PackRegion("isle-of-wight", "Isle of Wight", doubleArrayOf(-1.6, 50.5, -1.0, 50.8),
            listOf(PackPart("routing", "isle-of-wight-routing.tar", 0)))
        AreaRoutes.download(AreaRoutes.Plan(region, tiles, emptyList(), 0), File(out!!)) { _, _ -> }
        println("tiles ${tiles.size}")
    }
}
