package priv.seventeen.artist.orbit.converter.builder;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import priv.seventeen.artist.orbit.loader.component.BBElement;
import priv.seventeen.artist.orbit.loader.component.BBMeshFace;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class MeshBuilderTest {

    @Test
    void sortsInterleavedQuadLikeBlockbenchBeforeTriangulation() {
        Map<String, float[]> vertices = new LinkedHashMap<>();
        vertices.put("a", new float[]{0, 0, 0});
        vertices.put("b", new float[]{1, 0, 0});
        vertices.put("c", new float[]{1, 1, 0});
        vertices.put("d", new float[]{0, 1, 0});

        Map<String, float[]> uvs = new LinkedHashMap<>();
        uvs.put("a", new float[]{0, 0});
        uvs.put("b", new float[]{16, 0});
        uvs.put("c", new float[]{16, 16});
        uvs.put("d", new float[]{0, 16});

        BBElement element = new BBElement(
                UUID.randomUUID(), "mesh", "interleaved_quad",
                new float[]{0, 0, 0}, new float[]{0, 0, 0},
                false, false, 0, null, null, null, null,
                vertices, "flat", null, 0, null, null, null
        );
        Map<String, BBMeshFace> faces = new LinkedHashMap<>();
        // A,C,B,D crosses both diagonals if consumed as an already ordered quad.
        faces.put("face", new BBMeshFace(List.of("a", "c", "b", "d"), uvs, 0));
        element.setMeshFaces(faces);

        ObjectNode mesh = MeshBuilder.buildMesh(element, 0, 16, 16);
        assertNotNull(mesh);
        assertArrayEquals(new int[]{0, 1, 2, 0, 2, 3}, ints(mesh.get("triangles")));
        assertEquals(0, mesh.get("quads").size());

        JsonNode positions = mesh.get("vertices");
        assertArrayEquals(new double[]{0, 0, 0}, doubles(positions.get(0)), 1.0E-6);
        assertArrayEquals(new double[]{-1, 0, 0}, doubles(positions.get(1)), 1.0E-6);
        assertArrayEquals(new double[]{-1, 1, 0}, doubles(positions.get(2)), 1.0E-6);
        assertArrayEquals(new double[]{0, 1, 0}, doubles(positions.get(3)), 1.0E-6);
    }

    private static int[] ints(JsonNode node) {
        int[] values = new int[node.size()];
        for (int i = 0; i < node.size(); i++) values[i] = node.get(i).asInt();
        return values;
    }

    private static double[] doubles(JsonNode node) {
        double[] values = new double[node.size()];
        for (int i = 0; i < node.size(); i++) values[i] = node.get(i).asDouble();
        return values;
    }
}
