package ai.osmo.provider

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import ai.osmo.provider.WireJson.asArray
import ai.osmo.provider.WireJson.asObject
import ai.osmo.provider.WireJson.asString
import ai.osmo.provider.WireJson.arrayField
import ai.osmo.provider.WireJson.boolField
import ai.osmo.provider.WireJson.boolOrNull
import ai.osmo.provider.WireJson.intField
import ai.osmo.provider.WireJson.intOrNull
import ai.osmo.provider.WireJson.longField
import ai.osmo.provider.WireJson.longOrNull
import ai.osmo.provider.WireJson.numberField
import ai.osmo.provider.WireJson.numberOrNull
import ai.osmo.provider.WireJson.objectField
import ai.osmo.provider.WireJson.stringField
import ai.osmo.provider.WireJson.stringOrNull
import java.math.BigDecimal

class WireJsonTest {

    // ------------------------------------------------------------------
    // parse / write round trip
    // ------------------------------------------------------------------

    @Test
    fun `parse object round-trips through write preserving insertion order`() {
        val value = WireJson.parse("""{"a":1,"b":"two","c":[true,null],"d":{"e":3.5}}""")
        assertEquals(
            """{"a":1,"b":"two","c":[true,null],"d":{"e":3.5}}""",
            WireJson.write(value),
        )
    }

    @Test
    fun `parse empty object and array`() {
        assertEquals(JsonValue.ObjectValue(emptyMap()), WireJson.parse("{}"))
        assertEquals(JsonValue.ArrayValue(emptyList()), WireJson.parse("[]"))
    }

    @Test
    fun `parse scalars`() {
        assertEquals(JsonValue.StringValue("hi"), WireJson.parse("\"hi\""))
        assertEquals(JsonValue.NumberValue(BigDecimal("42")), WireJson.parse("42"))
        assertEquals(JsonValue.NumberValue(BigDecimal("-7")), WireJson.parse("-7"))
        assertEquals(JsonValue.BooleanValue(true), WireJson.parse("true"))
        assertEquals(JsonValue.BooleanValue(false), WireJson.parse("false"))
        assertEquals(JsonValue.NullValue, WireJson.parse("null"))
    }

    // ------------------------------------------------------------------
    // error reporting
    // ------------------------------------------------------------------

    @Test
    fun `trailing content reports offset after the top-level value`() {
        try {
            WireJson.parse("01x")
            fail("expected WireJsonException")
        } catch (e: WireJsonException) {
            assertEquals("Trailing content after top-level value at offset 1", e.message)
        }
    }

    @Test
    fun `unterminated string`() {
        try {
            WireJson.parse("\"unterminated")
            fail("expected WireJsonException")
        } catch (e: WireJsonException) {
            assertTrue("unexpected message: ${e.message}", (e.message ?: "").startsWith("Unterminated string at offset "))
        }
    }

    @Test
    fun `unterminated object`() {
        try {
            WireJson.parse("{\"a\":1")
            fail("expected WireJsonException")
        } catch (e: WireJsonException) {
            assertTrue("unexpected message: ${e.message}", (e.message ?: "").startsWith("Unterminated object at offset "))
        }
    }

    // ------------------------------------------------------------------
    // strict number grammar
    // ------------------------------------------------------------------

    @Test
    fun `rejects trailing dot`() { assertInvalidNumber("1.") }
    @Test
    fun `rejects leading dot`() { assertInvalidNumber(".5") }
    @Test
    fun `rejects bare plus`() { assertInvalidNumber("+1") }
    @Test
    fun `rejects bare minus`() { assertInvalidNumber("-") }

    @Test
    fun `leading zero parses then reports trailing content`() {
        try {
            WireJson.parse("01")
            fail("expected WireJsonException")
        } catch (e: WireJsonException) {
            assertEquals("Trailing content after top-level value at offset 1", e.message)
        }
    }

    private fun assertInvalidNumber(text: String) {
        try {
            WireJson.parse(text)
            fail("expected WireJsonException for '$text'")
        } catch (e: WireJsonException) {
            assertTrue("unexpected message: ${e.message}", (e.message ?: "").startsWith("Invalid number"))
        }
    }

    @Test
    fun `accepts valid integers and decimals`() {
        assertEquals(JsonValue.NumberValue(BigDecimal("0")), WireJson.parse("0"))
        assertEquals(JsonValue.NumberValue(BigDecimal("3.14")), WireJson.parse("3.14"))
        assertEquals(JsonValue.NumberValue(BigDecimal("-7")), WireJson.parse("-7"))
        assertEquals(JsonValue.NumberValue(BigDecimal("100")), WireJson.parse("100"))
    }

    // ------------------------------------------------------------------
    // typed accessors
    // ------------------------------------------------------------------

    @Test
    fun `asObject asArray asString return same instance or throw`() {
        val obj = WireJson.parse("{\"k\":\"v\"}") as JsonValue.ObjectValue
        assertSame(obj, obj.asObject())
        val arr = WireJson.parse("[1,2]") as JsonValue.ArrayValue
        assertSame(arr, arr.asArray())
        try {
            (WireJson.parse("42")).asString()
            fail("expected WireJsonException")
        } catch (e: WireJsonException) {
            assertTrue("unexpected message: ${e.message}", (e.message ?: "").startsWith("Expected JSON string but found number"))
        }
    }

    @Test
    fun `stringOrNull boolOrNull numberOrNull return null on wrong type`() {
        assertNull(WireJson.parse("42").stringOrNull())
        assertNull(WireJson.parse("\"x\"").boolOrNull())
        assertNull(WireJson.parse("null").numberOrNull())
        assertEquals("abc", WireJson.parse("\"abc\"").stringOrNull())
        assertEquals(true, WireJson.parse("true").boolOrNull())
        assertEquals(BigDecimal("2.5"), WireJson.parse("2.5").numberOrNull())
    }

    @Test
    fun `longOrNull requires integral scale`() {
        assertEquals(42L, WireJson.parse("42").longOrNull())
        assertEquals(3L, WireJson.parse("3.0").longOrNull())
        assertNull(WireJson.parse("3.5").longOrNull())
        assertNull(WireJson.parse("\"x\"").longOrNull())
    }

    @Test
    fun `intOrNull truncates to int`() {
        assertEquals(42, WireJson.parse("42").intOrNull())
        assertEquals(3, WireJson.parse("3.0").intOrNull())
        assertNull(WireJson.parse("3.5").intOrNull())
    }

    // ------------------------------------------------------------------
    // ObjectValue field accessors
    // ------------------------------------------------------------------

    @Test
    fun `object field accessors read typed values or null`() {
        val obj = WireJson.parse("""{"name":"a","n":7,"n2":7.0,"f":true,"arr":[1],"sub":{"x":1}}""") as JsonValue.ObjectValue
        assertEquals("a", obj.stringField("name"))
        assertEquals(7L, obj.longField("n"))
        assertEquals(7L, obj.longField("n2"))
        assertEquals(7, obj.intField("n"))
        assertEquals(true, obj.boolField("f"))
        assertEquals(listOf(JsonValue.NumberValue(BigDecimal("1"))), obj.arrayField("arr"))
        assertEquals(JsonValue.ObjectValue(mapOf("x" to JsonValue.NumberValue(BigDecimal("1")))), obj.objectField("sub")!!)
        assertNull(obj.stringField("missing"))
        assertNull(obj.longField("missing"))
    }

    @Test
    fun `arrayField returns empty list for missing key`() {
        val obj = WireJson.parse("{}") as JsonValue.ObjectValue
        assertEquals(emptyList<JsonValue>(), obj.arrayField("missing"))
    }

    @Test
    fun `arrayField throws when the value is not an array`() {
        val obj = WireJson.parse("""{"k":"not an array"}""") as JsonValue.ObjectValue
        try {
            obj.arrayField("k")
            fail("expected WireJsonException")
        } catch (e: WireJsonException) {
            assertTrue("unexpected message: ${e.message}", (e.message ?: "").startsWith("Expected JSON array but found string"))
        }
    }

    // ------------------------------------------------------------------
    // writer escaping
    // ------------------------------------------------------------------

    @Test
    fun `write escapes quotes backslash and control characters`() {
        assertEquals(buildString { append('"'); append('\\'); append('"'); append('"') }, WireJson.write(JsonValue.StringValue("\"")))
        assertEquals(buildString { append('"'); append('\\'); append('\\'); append('"') }, WireJson.write(JsonValue.StringValue("\\")))
        assertEquals(buildString { append('"'); append('\\'); append('n'); append('"') }, WireJson.write(JsonValue.StringValue("\n")))
        assertEquals(buildString { append('"'); append('\\'); append('t'); append('"') }, WireJson.write(JsonValue.StringValue("\t")))
        assertEquals(buildString { append('"'); append('\\'); append('r'); append('"') }, WireJson.write(JsonValue.StringValue("\r")))
        assertEquals(buildString { append('"'); append('\\'); append('b'); append('"') }, WireJson.write(JsonValue.StringValue("\b")))
        assertEquals(buildString { append('"'); append('\\'); append('f'); append('"') }, WireJson.write(JsonValue.StringValue("\u000c")))
    }

    @Test
    fun `write writes other control chars as unicode escapes and leaves non-ASCII raw`() {
        assertEquals(buildString { append('"'); append("\\u0001"); append('"') }, WireJson.write(JsonValue.StringValue("\u0001")))
        // U+007F and non-ASCII are NOT escaped by the writer.
        assertEquals("\"\u007f\"", WireJson.write(JsonValue.StringValue("\u007f")))
        assertEquals("\"héllo\"", WireJson.write(JsonValue.StringValue("héllo")))
    }

    @Test
    fun `write renders booleans numbers null compactly`() {
        assertEquals("true", WireJson.write(JsonValue.BooleanValue(true)))
        assertEquals("42", WireJson.write(JsonValue.NumberValue(BigDecimal("42"))))
        assertEquals("null", WireJson.write(JsonValue.NullValue))
        assertEquals("[1,\"two\",null]", WireJson.write(JsonValue.ArrayValue(listOf(
            JsonValue.NumberValue(BigDecimal("1")),
            JsonValue.StringValue("two"),
            JsonValue.NullValue,
        ))))
    }

    // ------------------------------------------------------------------
    // renderSchema
    // ------------------------------------------------------------------

    @Test
    fun `renderSchema emits additionalProperties false by default`() {
        val schema = JsonSchema(JsonType.OBJECT, properties = mapOf("name" to JsonSchema(JsonType.STRING)))
        val obj = WireJson.renderSchema(schema).asObject()
        assertEquals(JsonValue.BooleanValue(false), obj.fields["additionalProperties"])
    }

    @Test
    fun `renderSchema omits additionalProperties when allowed`() {
        val schema = JsonSchema(
            type = JsonType.OBJECT,
            properties = mapOf("name" to JsonSchema(JsonType.STRING)),
            allowAdditionalProperties = true,
        )
        val obj = WireJson.renderSchema(schema).asObject()
        assertNull(obj.fields["additionalProperties"])
    }

    @Test
    fun `renderSchema field ordering and conditionals`() {
        val schema = JsonSchema(
            type = JsonType.OBJECT,
            properties = mapOf(
                "name" to JsonSchema(JsonType.STRING, minLength = 1, maxLength = 10),
                "tags" to JsonSchema(JsonType.ARRAY, items = JsonSchema(JsonType.STRING)),
                "score" to JsonSchema(JsonType.NUMBER, minimum = BigDecimal("0"), maximum = BigDecimal("100")),
            ),
            required = setOf("name"),
            enumValues = setOf(JsonValue.StringValue("a"), JsonValue.StringValue("b")),
            allowAdditionalProperties = true,
        )
        val obj = WireJson.renderSchema(schema).asObject()

        assertEquals(JsonValue.StringValue("object"), obj.fields["type"])

        val props = (obj.fields["properties"] as JsonValue.ObjectValue).fields
        assertEquals(JsonValue.StringValue("string"), (props["name"] as JsonValue.ObjectValue).fields["type"])
        assertEquals(JsonValue.NumberValue(BigDecimal("1")), (props["name"] as JsonValue.ObjectValue).fields["minLength"])
        assertEquals(JsonValue.NumberValue(BigDecimal("10")), (props["name"] as JsonValue.ObjectValue).fields["maxLength"])
        assertEquals(JsonValue.StringValue("string"), tagsItemField(props).fields["type"])
        assertEquals(JsonValue.NumberValue(BigDecimal("0")), (props["score"] as JsonValue.ObjectValue).fields["minimum"])
        assertEquals(JsonValue.NumberValue(BigDecimal("100")), (props["score"] as JsonValue.ObjectValue).fields["maximum"])

        assertEquals(JsonValue.ArrayValue(listOf(JsonValue.StringValue("name"))), obj.fields["required"])
        assertEquals(
            JsonValue.ArrayValue(listOf(JsonValue.StringValue("a"), JsonValue.StringValue("b"))),
            obj.fields["enum"],
        )
        assertNull(obj.fields["additionalProperties"])
    }

    private fun tagsItemField(props: Map<String, JsonValue>): JsonValue.ObjectValue {
        return (props["tags"] as JsonValue.ObjectValue).fields["items"] as JsonValue.ObjectValue
    }

    @Test
    fun `duplicate object keys last-wins on parse`() {
        val obj = WireJson.parse("""{"k":1,"k":2}""") as JsonValue.ObjectValue
        assertEquals(JsonValue.NumberValue(BigDecimal("2")), obj.fields["k"])
    }

    @Test
    fun `node budget exceeded`() {
        try {
            WireJson.parse("[1,2,3,4,5]", maxNodes = 3)
            fail("expected WireJsonException")
        } catch (e: WireJsonException) {
            assertTrue("unexpected message: ${e.message}", (e.message ?: "").startsWith("JSON node budget exceeded at offset "))
        }
    }

    // ------------------------------------------------------------------
    // renderGeminiSchema — Gemini-native dialect must not emit additionalProperties
    // ------------------------------------------------------------------

    @Test
    fun `renderGeminiSchema strips additionalProperties at root and nested levels`() {
        val schema = JsonSchema(
            type = JsonType.OBJECT,
            properties = mapOf(
                "city" to JsonSchema(JsonType.STRING, minLength = 1, maxLength = 64),
                "device" to JsonSchema(
                    type = JsonType.OBJECT,
                    properties = mapOf("index" to JsonSchema(JsonType.INTEGER)),
                    required = setOf("index"),
                ),
                "tags" to JsonSchema(JsonType.ARRAY, items = JsonSchema(JsonType.STRING)),
            ),
            required = setOf("city", "device"),
        )
        val obj = WireJson.renderGeminiSchema(schema).asObject()

        // Gemini never emits the unsupported keyword, at the root or nested.
        assertNull(obj.fields["additionalProperties"])
        assertEquals(JsonValue.StringValue("object"), obj.fields["type"])

        val props = (obj.fields["properties"] as JsonValue.ObjectValue).fields
        val city = props["city"] as JsonValue.ObjectValue
        assertEquals(JsonValue.StringValue("string"), city.fields["type"])
        assertEquals(JsonValue.NumberValue(BigDecimal("1")), city.fields["minLength"])
        assertEquals(JsonValue.NumberValue(BigDecimal("64")), city.fields["maxLength"])

        val device = props["device"] as JsonValue.ObjectValue
        assertEquals(JsonValue.StringValue("object"), device.fields["type"])
        val deviceProps = (device.fields["properties"] as JsonValue.ObjectValue).fields
        assertEquals(
            JsonValue.StringValue("integer"),
            (deviceProps["index"] as JsonValue.ObjectValue).fields["type"],
        )
        assertEquals(
            JsonValue.ArrayValue(listOf(JsonValue.StringValue("index"))),
            device.fields["required"],
        )

        val tags = props["tags"] as JsonValue.ObjectValue
        assertEquals(JsonValue.StringValue("array"), tags.fields["type"])
        assertEquals(
            JsonValue.StringValue("string"),
            (tags.fields["items"] as JsonValue.ObjectValue).fields["type"],
        )

        assertEquals(
            JsonValue.ArrayValue(listOf(JsonValue.StringValue("city"), JsonValue.StringValue("device"))),
            obj.fields["required"],
        )
    }

    @Test
    fun `renderGeminiSchema never emits additionalProperties even when allowed`() {
        val schema = JsonSchema(
            type = JsonType.OBJECT,
            properties = mapOf("name" to JsonSchema(JsonType.STRING)),
            allowAdditionalProperties = true,
        )
        val obj = WireJson.renderGeminiSchema(schema).asObject()
        assertNull(obj.fields["additionalProperties"])
        assertEquals(JsonValue.StringValue("object"), obj.fields["type"])
    }

    @Test
    fun `renderGeminiSchema keeps enum and bounds keywords`() {
        val schema = JsonSchema(
            type = JsonType.NUMBER,
            enumValues = setOf(JsonValue.StringValue("0"), JsonValue.StringValue("1")),
            minimum = BigDecimal("0"),
            maximum = BigDecimal("3"),
        )
        val obj = WireJson.renderGeminiSchema(schema).asObject()

        assertEquals(JsonValue.StringValue("number"), obj.fields["type"])
        assertEquals(
            JsonValue.ArrayValue(listOf(JsonValue.StringValue("0"), JsonValue.StringValue("1"))),
            obj.fields["enum"],
        )
        assertEquals(JsonValue.NumberValue(BigDecimal("0")), obj.fields["minimum"])
        assertEquals(JsonValue.NumberValue(BigDecimal("3")), obj.fields["maximum"])
    }
}

