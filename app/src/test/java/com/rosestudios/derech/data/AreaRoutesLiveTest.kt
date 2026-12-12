package com.rosestudios.derech.data

import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class AreaRoutesLiveTest {
    /** DERECH_ENGLAND_INDEX=<england-routing-index.json> DERECH_ROUTES_OUT=<file> */
    @Test fun gateshead() {
        val idx = System.getenv("DERECH_ENGLAND_INDEX"); val out = System.getenv("DERECH_ROUTES_OUT")
        assumeTrue(idx != null && out != null)
        val o = JSONObject(File(idx!!).readText())
        val box = doubleArrayOf(-2.35, 53.45, -2.20, 53.52) // Salford
        val arr = o.getJSONArray("tiles")
        val tiles = (0 until arr.length()).map { arr.getJSONArray(it) }
            .map { AreaRoutes.Tile(it.getString(0), it.getLong(1), it.getLong(2)) }
            .filter { t -> AreaRoutes.tileBox(t.name)!!.let { b -> b[0] < box[2] && box[0] < b[2] && b[1] < box[3] && box[1] < b[3] } }
        val ch = o.getJSONArray("chunks"); val chunks = (0 until ch.length()).map { ch.getString(it) }
        val region = PackRegion("england", "England", doubleArrayOf(-6.0, 49.0, 2.0, 56.0), listOf(PackPart("routing", "england-routing.tar", 0, chunks)))
        val t0 = System.currentTimeMillis()
        AreaRoutes.download(AreaRoutes.Plan(region, tiles, chunks, o.getLong("chunkSize")), File(out!!)) { d, t -> println("progress $d / $t at ${System.currentTimeMillis() - t0} ms") }
    }
}
