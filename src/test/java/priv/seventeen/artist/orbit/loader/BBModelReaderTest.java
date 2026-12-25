package priv.seventeen.artist.orbit.loader;

import org.junit.jupiter.api.Test;
import priv.seventeen.artist.orbit.loader.component.BBTexture;
import java.io.ByteArrayInputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;

class BBModelReaderTest {
    @Test void preservesMeshAndCubeFaces() throws Exception {
        String json = "{\"elements\":[{\"faces\":{\"xyz\":{\"vertices\":[\"a\",\"b\",\"c\"],"
                + "\"uv\":{\"a\":[2,3]},\"texture\":1},\"xyz2\":{\"vertices\":[]}},\"type\":\"mesh\"},"
                + "{\"type\":\"cube\",\"faces\":{\"east\":{\"texture\":0}}}]}";
        BBModelReader reader = new BBModelReader();
        for (var model : java.util.List.of(reader.read(json), reader.read(new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8))))) {
            var faces = model.elements().get(0).meshFaces();
            assertEquals(2, faces.size());
            assertTrue(faces.get("xyz").isTriangle());
            assertEquals(1, faces.get("xyz").texture());
            assertArrayEquals(new float[]{2, 3}, faces.get("xyz").uv().get("a"));
            assertEquals(-1, faces.get("xyz2").texture());
            assertEquals(0, model.elements().get(1).faces().east().texture());
        }
    }

    @Test void usesEmbeddedDimensionsWithoutRasterizing() {
        for (int h : new int[]{0, 15, 16, 17, 32, 48}) {
            byte[] png = ByteBuffer.allocate(24).putLong(0x89504e470d0a1a0aL).putInt(13)
                    .putInt(0x49484452).putInt(16).putInt(h).array();
            BBTexture texture = new BBTexture("tex", "0", 64, 64, 0, 0,
                    "data:image/png;base64," + Base64.getEncoder().encodeToString(png),
                    null, null, 7, 1, "loop", null, false) {
                @Override public java.awt.image.BufferedImage image() { throw new AssertionError(); }
            };
            assertEquals(h == 32 ? 2 : h == 48 ? 3 : 1, texture.frameCount());
        }
    }
}
