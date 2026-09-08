package priv.seventeen.artist.orbit.converter.builder;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import priv.seventeen.artist.orbit.loader.component.BBElement;
import priv.seventeen.artist.orbit.loader.component.BBMeshFace;

import java.util.*;

public class MeshBuilder {

    private static final JsonNodeFactory F = JsonNodeFactory.instance;

    private MeshBuilder() {}

    /**
     * Converts a mesh BBElement into a JSON mesh node for the geo format.
     * Vertices are unrolled (per-face per-vertex) so that each vertex carries its own UV and normal.
     * Blockbench does not guarantee that the four keys in a mesh face are stored in perimeter order.
     * Quad faces are therefore sorted with the same geometric test as Blockbench and triangulated here.
     * Keeping only triangles also makes the generated topology unambiguous for every renderer.
     *
     * @param element   the mesh element
     * @param textureID texture filter (-999 = accept all)
     * @param texWidth  texture UV width for normalization
     * @param texHeight texture UV height for normalization
     * @return the mesh JSON node, or null if no faces match the texture filter
     */
    public static ObjectNode buildMesh(BBElement element, int textureID, int texWidth, int texHeight) {
        if (element.meshFaces() == null || element.vertices() == null) return null;
        if (texWidth <= 0) texWidth = 16;
        if (texHeight <= 0) texHeight = 16;

        Map<String, float[]> srcVertices = element.vertices();
        Map<String, BBMeshFace> srcFaces = element.meshFaces();

        List<float[]> outPositions = new ArrayList<>();
        List<float[]> outNormals = new ArrayList<>();
        List<float[]> outUvs = new ArrayList<>();
        List<Integer> triIndices = new ArrayList<>();

        int faceCount = 0;

        for (Map.Entry<String, BBMeshFace> entry : srcFaces.entrySet()) {
            BBMeshFace face = entry.getValue();
            if (face.vertices() == null || face.vertices().size() < 3) continue;

            if (textureID != -999 && face.texture() != textureID) continue;

            List<String> vkeys = getSortedVertices(srcVertices, face.vertices());
            int vertCount = vkeys.size();
            if (vertCount < 3 || vertCount > 4) continue;

            float[] normal = calculateFaceNormal(srcVertices, vkeys);
            float nxFlipped = -normal[0];

            int baseIndex = outPositions.size();

            for (String vkey : vkeys) {
                float[] pos = srcVertices.get(vkey);
                if (pos == null) pos = new float[]{0, 0, 0};

                outPositions.add(new float[]{-pos[0], pos[1], pos[2]});
                outNormals.add(new float[]{nxFlipped, normal[1], normal[2]});

                float[] uv = face.uv() != null ? face.uv().get(vkey) : null;
                if (uv != null && uv.length >= 2) {
                    outUvs.add(new float[]{uv[0] / texWidth, uv[1] / texHeight});
                } else {
                    outUvs.add(new float[]{0, 0});
                }
            }

            if (vertCount == 3) {
                triIndices.add(baseIndex);
                triIndices.add(baseIndex + 1);
                triIndices.add(baseIndex + 2);
            } else {
                // Matches Blockbench's BufferGeometry topology after getSortedVertices():
                // (0,1,2) + (0,2,3). The client reverses winding after Orbit's X mirror.
                triIndices.add(baseIndex);
                triIndices.add(baseIndex + 1);
                triIndices.add(baseIndex + 2);
                triIndices.add(baseIndex);
                triIndices.add(baseIndex + 2);
                triIndices.add(baseIndex + 3);
            }

            faceCount++;
        }

        if (faceCount == 0) return null;

        ObjectNode mesh = F.objectNode();
        mesh.put("name", element.name() != null ? element.name() : "mesh");

        float[] origin = element.origin();
        if (origin != null && origin.length == 3) {
            mesh.set("origin", vec3(-origin[0], origin[1], origin[2]));
        }

        float[] rotation = element.rotation();
        if (rotation != null && rotation.length == 3) {
            mesh.set("rotation", vec3(-rotation[0], -rotation[1], rotation[2]));
        }

        mesh.set("vertices", toFloat2DArray(outPositions));
        mesh.set("normals", toFloat2DArray(outNormals));
        mesh.set("uvs", toFloat2DArray(outUvs));
        mesh.set("triangles", toIntArray(triIndices));
        // Retain the field for schema compatibility. New Orbit output canonicalizes quads into triangles.
        mesh.set("quads", F.arrayNode());

        return mesh;
    }

    private static float[] calculateFaceNormal(Map<String, float[]> vertices, List<String> vkeys) {
        float[] v0 = vertices.getOrDefault(vkeys.get(0), new float[]{0, 0, 0});
        float[] v1 = vertices.getOrDefault(vkeys.get(1), new float[]{0, 0, 0});
        float[] v2 = vertices.getOrDefault(vkeys.get(2), new float[]{0, 0, 0});

        float ax = v1[0] - v0[0], ay = v1[1] - v0[1], az = v1[2] - v0[2];
        float bx = v2[0] - v0[0], by = v2[1] - v0[1], bz = v2[2] - v0[2];

        float nx = ay * bz - az * by;
        float ny = az * bx - ax * bz;
        float nz = ax * by - ay * bx;

        float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (len > 0.0001f) {
            nx /= len;
            ny /= len;
            nz /= len;
        }
        return new float[]{nx, ny, nz};
    }

    /**
     * Java equivalent of Blockbench MeshFace#getSortedVertices(). A bbmodel quad may contain
     * diagonally interleaved keys (for example A,C,B,D); treating that array as perimeter order
     * creates crossing/oversized triangles and makes the mesh appear to explode.
     */
    private static List<String> getSortedVertices(Map<String, float[]> vertices, List<String> keys) {
        if (keys.size() < 4) return keys;

        float[] v0 = vertices.get(keys.get(0));
        float[] v1 = vertices.get(keys.get(1));
        float[] v2 = vertices.get(keys.get(2));
        float[] v3 = vertices.get(keys.get(3));
        if (!isVec3(v0) || !isVec3(v1) || !isVec3(v2) || !isVec3(v3)) return keys;

        if (isOnOppositeSide(v1, v2, v0, v3)) {
            return Arrays.asList(keys.get(2), keys.get(0), keys.get(1), keys.get(3));
        }
        if (isOnOppositeSide(v0, v1, v2, v3)) {
            return Arrays.asList(keys.get(0), keys.get(2), keys.get(1), keys.get(3));
        }
        return keys;
    }

    private static boolean isOnOppositeSide(float[] base1, float[] base2, float[] top, float[] check) {
        double dx = base2[0] - base1[0];
        double dy = base2[1] - base1[1];
        double dz = base2[2] - base1[2];
        double lengthSquared = dx * dx + dy * dy + dz * dz;
        if (lengthSquared < 1.0E-12) return false;

        double t = ((top[0] - base1[0]) * dx
                + (top[1] - base1[1]) * dy
                + (top[2] - base1[2]) * dz) / lengthSquared;
        double normalX = base1[0] + t * dx - top[0];
        double normalY = base1[1] + t * dy - top[1];
        double normalZ = base1[2] + t * dz - top[2];

        return normalX * (check[0] - base2[0])
                + normalY * (check[1] - base2[1])
                + normalZ * (check[2] - base2[2]) > 0.0;
    }

    private static boolean isVec3(float[] value) {
        return value != null && value.length >= 3;
    }

    private static ArrayNode vec3(float x, float y, float z) {
        return F.arrayNode().add(x).add(y).add(z);
    }

    private static ArrayNode toFloat2DArray(List<float[]> list) {
        ArrayNode arr = F.arrayNode();
        for (float[] v : list) {
            ArrayNode inner = F.arrayNode();
            for (float f : v) inner.add(f);
            arr.add(inner);
        }
        return arr;
    }

    private static ArrayNode toIntArray(List<Integer> list) {
        ArrayNode arr = F.arrayNode();
        for (int i : list) arr.add(i);
        return arr;
    }
}
