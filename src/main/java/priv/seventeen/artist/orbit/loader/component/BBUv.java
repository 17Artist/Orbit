package priv.seventeen.artist.orbit.loader.component;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;

public class BBUv {
    @JsonProperty("uv")
    private final float[] uv;

    @JsonProperty("texture")
    private final int texture;

    @JsonProperty("rotation")
    private final int rotation;

    @JsonCreator
    public BBUv(
            @JsonProperty("uv") float[] uv,
            @JsonProperty("texture") JsonNode texture,
            @JsonProperty("rotation") int rotation) {
        this(uv, texture != null && texture.isIntegralNumber() && texture.canConvertToInt()
                ? texture.intValue() : -1, rotation);
    }

    /** Preserve the existing Java constructor; missing/untextured JSON is not texture index zero. */
    public BBUv(float[] uv, int texture, int rotation) {
        this.uv = uv;
        this.texture = texture;
        this.rotation = rotation;
    }

    public float[] uv() { return uv; }
    public int texture() { return texture; }
    public int rotation() { return rotation; }

    public boolean hasTexture() {
        return texture >= 0;
    }
}
