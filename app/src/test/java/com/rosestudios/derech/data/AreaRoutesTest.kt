package com.rosestudios.derech.data

import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class AreaRoutesTest {
    @Test fun tileSquares() {
        assertArrayEquals(doubleArrayOf(-4.0, 50.0, 0.0, 54.0), AreaRoutes.tileBox("0/003/194.gph"), 1e-9)
        assertArrayEquals(doubleArrayOf(-2.0, 50.0, -1.0, 51.0), AreaRoutes.tileBox("1/050/578.gph"), 1e-9)
        assertEquals(0.25, AreaRoutes.tileBox("2/000/768/224.gph")!!.let { it[2] - it[0] }, 1e-9)
    }

    private fun plan(o: JSONObject, box: DoubleArray): AreaRoutes.Plan {
        val arr = o.getJSONArray("tiles")
        val tiles = (0 until arr.length()).map { arr.getJSONArray(it) }
            .map { AreaRoutes.Tile(it.getString(0), it.getLong(1), it.getLong(2)) }
            .filter { t -> AreaRoutes.tileBox(t.name)!!.let { b -> b[0] < box[2] && box[0] < b[2] && b[1] < box[3] && box[1] < b[3] } }
        val region = PackRegion("isle-of-wight", "Isle of Wight", doubleArrayOf(-1.6, 50.5, -1.0, 50.8),
            listOf(PackPart("routing", "isle-of-wight-routing.tar", 0)))
        return AreaRoutes.Plan(region, tiles, emptyList(), 0)
    }

    /** Live: DERECH_ROUTES_INDEX=<isle-of-wight-routing-index.json> DERECH_ROUTES_OUT=<file>. Two areas share one file. */
    @Test fun twoAreasShareOneFile() {
        val idx = System.getenv("DERECH_ROUTES_INDEX"); val out = System.getenv("DERECH_ROUTES_OUT")
        assumeTrue(idx != null && out != null)
        val o = JSONObject(File(idx!!).readText())
        val f = File(out!!); f.delete()
        val a = plan(o, doubleArrayOf(-1.35, 50.66, -1.25, 50.72))   // Newport
        val b = plan(o, doubleArrayOf(-1.20, 50.70, -1.10, 50.74))   // Ryde
        AreaRoutes.download(a, f) { _, _ -> }
        val missing = AreaRoutes.missing(b, f)
        println("second area: ${b.tiles.size} tiles, ${missing.tiles.size} new")
        assertTrue(missing.tiles.size < b.tiles.size)
        AreaRoutes.download(b, f) { _, _ -> }
        assertEquals((a.tiles + b.tiles).map { it.name }.toSet(), AreaRoutes.existing(f).first)
    }
}
