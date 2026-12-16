package com.sanatanai.android.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PartialJsonTest {
    @Test
    fun parsesCompleteJson() {
        val json = parsePartialJson("""{"a":1,"b":[true,null,"x\n\u0041"],"c":{"d":-2.5e1}}""") as Json.Obj
        assertEquals(1.0, json.number("a")!!, 0.0)
        val b = json.fields["b"] as Json.Arr
        assertEquals(listOf(Json.Bool(true), Json.Null, Json.Str("x\nA")), b.items)
        assertEquals(-25.0, ((json.fields["c"] as Json.Obj).number("d"))!!, 0.0)
    }

    @Test
    fun keepsAnUnfinishedString() {
        val json = parsePartialJson("""{"time":"6:00 am","heading":"Wake u""") as Json.Obj
        assertEquals("6:00 am", json.string("time"))
        assertEquals("Wake u", json.string("heading"))
    }

    @Test
    fun dropsADanglingKeyAndValue() {
        val json = parsePartialJson("""{"a":"x","b":""") as Json.Obj
        assertEquals(setOf("a"), json.fields.keys)
        val json2 = parsePartialJson("""{"a":"x","bb""") as Json.Obj
        assertEquals(setOf("a"), json2.fields.keys)
    }

    @Test
    fun readsAnArrayThatIsStillArriving() {
        val arr = parsePartialJson("""[{"index":1,"text":"a"},{"index":2,"te""") as Json.Arr
        assertEquals(2, arr.items.size)
        assertEquals(2.0, (arr.items[1] as Json.Obj).number("index")!!, 0.0)
    }

    @Test
    fun handlesHalfArrivedEscapes() {
        assertEquals(Json.Str("a"), parsePartialJson("\"a\\"))
        assertEquals(Json.Str("a"), parsePartialJson("\"a\\u00"))
        assertEquals(Json.Str("aA"), parsePartialJson("\"a\\u0041"))
    }

    @Test
    fun emptyInputIsNull() {
        assertNull(parsePartialJson(""))
        assertNull(parsePartialJson("   "))
        assertTrue(parsePartialJson("[") is Json.Arr)
    }
}
