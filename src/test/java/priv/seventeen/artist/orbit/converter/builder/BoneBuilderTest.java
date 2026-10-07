package priv.seventeen.artist.orbit.converter.builder;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import priv.seventeen.artist.orbit.loader.BBModelReader;
import priv.seventeen.artist.orbit.loader.component.BBElement;
import priv.seventeen.artist.orbit.loader.component.BBModel;
import priv.seventeen.artist.orbit.loader.component.BBUv;

import java.lang.reflect.Method;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BoneBuilderTest {
    private static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    private static final List<String> DIRECTIONS = List.of("north", "east", "south", "west", "up", "down");

    @Test
    void uniformBoxOnlyBelongsToItsFaceTextureIndex() throws Exception {
        ObjectNode input = element(true, false, 3);
        ObjectNode own = convert(input, 3);
        assertNotNull(own);
        assertTrue(own.get("uv").isArray());
        for (int other : new int[]{0, 1, 2, 4, 5}) assertNull(convert(input, other));
    }

    @Test
    void compactMirrorIsPreservedWithoutChangingLayout() throws Exception {
        ObjectNode own = convert(element(true, true, 1), 1);
        assertTrue(own.get("mirror").asBoolean());
        numbers(own.get("uv"), 0, 0);
    }

    @Test
    void fractionalOffsetsAreNotTruncated() throws Exception {
        ObjectNode input = element(true, false, 1);
        input.set("uv_offset", JSON.createArrayNode().add(0.25).add(-0.75));
        numbers(convert(input, 1).get("uv"), 0.25, -0.75);
    }

    @Test
    void singleTextureSentinelAcceptsCompleteBoxAcrossFaceOwners() throws Exception {
        ObjectNode input = element(true, true, 0);
        ((ObjectNode) input.path("faces").path("north")).put("texture", 7);
        ObjectNode own = convert(input, -999);
        assertTrue(own.get("uv").isArray());
        assertTrue(own.path("mirror").asBoolean());
    }

    @Test
    void mixedTexturesProduceOnlyTheirOwnExplicitFaces() throws Exception {
        ObjectNode input = element(true, false, 0);
        for (String name : List.of("south", "west", "down"))
            ((ObjectNode) input.path("faces").path(name)).put("texture", 1);
        ObjectNode first = convert(input, 0), second = convert(input, 1);
        assertEquals(3, first.path("uv").size());
        assertEquals(3, second.path("uv").size());
        assertTrue(first.path("uv").has("north"));
        assertFalse(first.path("uv").has("south"));
        assertTrue(second.path("uv").has("south"));
        assertFalse(second.path("uv").has("north"));
        assertNull(convert(input, 2));
        assertFalse(first.has("mirror"));
        assertFalse(second.has("mirror"));
    }

    @Test
    void nullUntexturedAndMissingFacesNeverRegenerateAWholeBox() throws Exception {
        ObjectNode input = element(true, false, 0);
        ObjectNode faces = (ObjectNode) input.get("faces");
        faces.remove("north");
        ((ObjectNode) faces.get("east")).putNull("texture");
        ((ObjectNode) faces.get("south")).put("texture", false);
        ((ObjectNode) faces.get("west")).remove("texture");
        ((ObjectNode) faces.get("up")).put("texture", -1);
        ObjectNode own = convert(input, 0);
        assertEquals(1, own.path("uv").size());
        assertTrue(own.path("uv").has("down"));
        assertEquals(1, convert(input, -999).path("uv").size());
        assertNull(convert(input, 1));
    }

    @Test
    void noValidTextureFacesProduceNoCubeIncludingSentinel() throws Exception {
        ObjectNode input = element(true, false, -1);
        assertNull(convert(input, 0));
        assertNull(convert(input, -999));
        input.remove("faces");
        assertNull(convert(input, 0));
        assertNull(convert(input, -999));
    }

    @Test
    void mirroredPartialBoxUsesSavedSignedFaceUvsOnlyOnce() throws Exception {
        ObjectNode input = element(true, true, 1);
        ObjectNode faces = (ObjectNode) input.get("faces");
        faces.remove("east");
        ((ObjectNode) faces.get("north")).set("uv", JSON.createArrayNode().add(12).add(4).add(4).add(10));
        ObjectNode own = convert(input, 1);
        assertFalse(own.has("mirror"));
        numbers(own.path("uv").path("north").get("uv"), 12, 4);
        numbers(own.path("uv").path("north").get("uv_size"), -8, 6);
    }

    @Test
    void missingSavedUvsReconstructMirroredBoxLayoutWithFractionalOffset() throws Exception {
        ObjectNode input = element(true, true, 1);
        input.set("uv_offset", JSON.createArrayNode().add(0.25).add(0.75));
        ObjectNode faces = (ObjectNode) input.get("faces");
        faces.remove("south");
        for (JsonNode face : faces) ((ObjectNode) face).remove("uv");
        ObjectNode own = convert(input, 1);
        assertFalse(own.has("mirror"));
        numbers(own.path("uv").path("east").get("uv"), 16.25, 4.75);
        numbers(own.path("uv").path("east").get("uv_size"), -4, 6);
        numbers(own.path("uv").path("west").get("uv"), 4.25, 4.75);
        numbers(own.path("uv").path("north").get("uv"), 12.25, 4.75);
        numbers(own.path("uv").path("up").get("uv"), 12.25, 0.75);
        numbers(own.path("uv").path("up").get("uv_size"), -8, 4);
    }

    @Test
    void explicitFaceRotationAndOrdinaryUvsArePreserved() throws Exception {
        ObjectNode input = element(false, false, 1);
        ((ObjectNode) input.path("faces").path("north")).put("rotation", 90);
        ObjectNode own = convert(input, 1);
        assertEquals(90, own.path("uv").path("north").path("uv_rotation").asInt());
        numbers(own.path("uv").path("north").get("uv"), 4, 4);
        numbers(own.path("uv").path("north").get("uv_size"), 8, 6);
        numbers(own.path("uv").path("up").get("uv"), 4, 0);
        numbers(own.path("uv").path("up").get("uv_size"), 8, 4);
        assertNull(convert(input, 0));
        ObjectNode box = element(true, false, 1);
        ((ObjectNode) box.path("faces").path("north")).put("rotation", 90);
        assertEquals(90, convert(box, 1).path("uv").path("north").path("uv_rotation").asInt());
    }

    @Test
    void textureJsonCannotCoerceMissingOrNonIndicesToZero() throws Exception {
        for (String json : List.of("{}", "{\"texture\":null}", "{\"texture\":false}",
                "{\"texture\":true}", "{\"texture\":\"0\"}", "{\"texture\":0.5}",
                "{\"texture\":2147483648}", "{\"texture\":-1}")) {
            assertFalse(JSON.readValue(json, BBUv.class).hasTexture(), json);
        }
        assertEquals(0, JSON.readValue("{\"texture\":0}", BBUv.class).texture());
        assertTrue(new BBUv(new float[]{0, 0, 1, 1}, 0, 90).hasTexture());
    }

    @Test
    void enabledFalseDoesNotInventASeparateHiddenFaceRule() throws Exception {
        ObjectNode input = element(true, false, 1);
        ((ObjectNode) input.path("faces").path("north")).put("enabled", false);
        assertTrue(convert(input, 1).path("uv").isArray());
    }

    private static ObjectNode element(boolean box, boolean mirror, int texture) {
        ObjectNode element = JSON.createObjectNode();
        element.put("type", "cube"); element.put("box_uv", box); element.put("mirror_uv", mirror);
        element.set("from", JSON.createArrayNode().add(0).add(0).add(0));
        element.set("to", JSON.createArrayNode().add(8.5).add(6.5).add(4.5));
        element.set("uv_offset", JSON.createArrayNode().add(0).add(0));
        ObjectNode faces = JSON.createObjectNode();
        float[][] layout = {{4, 4, 12, 10}, {0, 4, 4, 10}, {16, 4, 24, 10},
                {12, 4, 16, 10}, {12, 4, 4, 0}, {20, 0, 12, 4}};
        for (int i = 0; i < DIRECTIONS.size(); i++) {
            ObjectNode face = JSON.createObjectNode(); face.put("texture", texture);
            ArrayNode uv = JSON.createArrayNode(); for (float number : layout[i]) uv.add(number);
            face.set("uv", uv); faces.set(DIRECTIONS.get(i), face);
        }
        element.set("faces", faces); return element;
    }

    private static ObjectNode convert(ObjectNode input, int texture) throws Exception {
        BBElement element = JSON.treeToValue(input, BBElement.class);
        BBModel model = new BBModelReader().read("{\"meta\":{\"model_format\":\"free\"}}");
        Method method = BoneBuilder.class.getDeclaredMethod("createCube", BBElement.class, int.class, BBModel.class);
        method.setAccessible(true);
        return (ObjectNode) method.invoke(null, element, texture, model);
    }

    private static void numbers(JsonNode actual, double... expected) {
        assertNotNull(actual); assertEquals(expected.length, actual.size());
        for (int i = 0; i < expected.length; i++) assertEquals(expected[i], actual.get(i).asDouble(), 1.0E-6);
    }
}
