package priv.seventeen.artist.orbit.loader.component;

import com.fasterxml.jackson.annotation.JsonProperty;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

public class BBElementFace {
    @JsonProperty("north")
    private final BBUv north;
    @JsonProperty("east")
    private final BBUv east;
    @JsonProperty("south")
    private final BBUv south;
    @JsonProperty("west")
    private final BBUv west;
    @JsonProperty("up")
    private final BBUv up;
    @JsonProperty("down")
    private final BBUv down;

    public BBElementFace(
            @JsonProperty("north") BBUv north,
            @JsonProperty("east") BBUv east,
            @JsonProperty("south") BBUv south,
            @JsonProperty("west") BBUv west,
            @JsonProperty("up") BBUv up,
            @JsonProperty("down") BBUv down) {
        this.north = north;
        this.east = east;
        this.south = south;
        this.west = west;
        this.up = up;
        this.down = down;
    }

    // Mesh faces have arbitrary keys. Bind those here instead of retaining the whole
    // document as a second JsonNode tree just to revisit elements[].faces.
    private Map<String, BBMeshFace> meshFaces;

    @JsonAnySetter
    public void readMeshFace(String name, JsonNode faceNode) {
        if (faceNode == null || !faceNode.isObject()) return;
        List<String> vertices = new ArrayList<>();
        JsonNode verticesNode = faceNode.get("vertices");
        if (verticesNode != null && verticesNode.isArray()) {
            for (JsonNode v : verticesNode) {
                vertices.add(v.asText());
            }
        }

        Map<String, float[]> uv = new LinkedHashMap<>();
        JsonNode uvNode = faceNode.get("uv");
        if (uvNode != null && uvNode.isObject()) {
            Iterator<Map.Entry<String, JsonNode>> uvFields = uvNode.fields();
            while (uvFields.hasNext()) {
                Map.Entry<String, JsonNode> uvEntry = uvFields.next();
                JsonNode uvArray = uvEntry.getValue();
                if (uvArray.isArray() && uvArray.size() >= 2) {
                    uv.put(uvEntry.getKey(), new float[]{
                            (float) uvArray.get(0).asDouble(),
                            (float) uvArray.get(1).asDouble()
                    });
                }
            }
        }

        int texture = faceNode.has("texture") ? faceNode.get("texture").asInt(-1) : -1;
        if (meshFaces == null) meshFaces = new LinkedHashMap<>();
        meshFaces.put(name, new BBMeshFace(vertices, uv, texture));
    }

    Map<String, BBMeshFace> meshFaces() {
        return meshFaces == null ? new LinkedHashMap<>() : meshFaces;
    }

    public BBUv north() { return north; }
    public BBUv east() { return east; }
    public BBUv south() { return south; }
    public BBUv west() { return west; }
    public BBUv up() { return up; }
    public BBUv down() { return down; }

    public Map<String, BBUv> toMap() {
        if (north == null && east == null && south == null && west == null && up == null && down == null) {
            return Collections.emptyMap();
        }
        Map<String, BBUv> map = new HashMap<>();
        if (north != null) map.put("north", north);
        if (south != null) map.put("south", south);
        if (east != null) map.put("east", east);
        if (west != null) map.put("west", west);
        if (up != null) map.put("up", up);
        if (down != null) map.put("down", down);
        return map;
    }
}
