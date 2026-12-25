package priv.seventeen.artist.orbit.converter.builder;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import priv.seventeen.artist.orbit.calculator.BezierConverter;
import priv.seventeen.artist.orbit.loader.component.*;

import java.io.IOException;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.util.*;

public class AnimationBuilder {

    private static final String ROTATION = "rotation";
    private static final String POSITION = "position";
    private static final String SCALE = "scale";
    private static final String FOV = "fov";
    private static final JsonNodeFactory F = JsonNodeFactory.instance;

    private AnimationBuilder() {}

    private static final ObjectMapper WRITER = new ObjectMapper();

    public static String convertAnimation(BBModel model) {
        if (model.animations() == null || model.animations().isEmpty()) return null;

        // Keep insertion order and last-write-wins for duplicate animation names.
        Map<String, BBAnimation> named = new LinkedHashMap<>();
        for (BBAnimation clip : model.animations()) {
            if (clip.name() != null) named.put(clip.name(), clip);
        }
        StringWriter buffer = new StringWriter();
        try (JsonGenerator out = WRITER.getFactory().createGenerator(buffer)) {
            out.writeStartObject();
            out.writeStringField("format_version", "1.8.0");
            out.writeObjectFieldStart("animations");
            for (BBAnimation clip : named.values()) {
                out.writeFieldName(clip.name());
                writeAnimation(out, clip, model.isV5Format());
            }
            out.writeEndObject();
            out.writeEndObject();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return buffer.toString();
    }

    private static void writeAnimation(JsonGenerator out, BBAnimation animation, boolean v5) throws IOException {
        out.writeStartObject();
        if ("hold".equals(animation.loop())) out.writeStringField("loop", "hold_on_last_frame");
        else out.writeBooleanField("loop", "loop".equals(animation.loop()));
        out.writeNumberField("animation_length", animation.length());

        Map<String, Map<String, List<BBKeyFrame>>> bones = new LinkedHashMap<>();
        Map<String, Map<String, List<BBKeyFrame>>> cameras = new LinkedHashMap<>();
        ObjectNode sound = F.objectNode(), particle = F.objectNode(), timeline = F.objectNode();
        if (animation.animators() != null) {
            for (BBAnimator animator : animation.animators().values()) {
                if ("effect".equalsIgnoreCase(animator.type()) && animator.keyFrames() != null) {
                    processEffectFrames(animator, sound, particle, timeline);
                } else if (animator.name() != null) {
                    boolean camera = "camera".equals(animator.type());
                    Map<String, List<BBKeyFrame>> channels = sortByChannel(animator);
                    channels.remove(camera ? SCALE : FOV);
                    channels.values().removeIf(frames -> !hasData(frames));
                    if (!channels.isEmpty()) (camera ? cameras : bones).put(animator.name(), channels);
                }
            }
        }
        writeTracks(out, "bones", bones, v5);
        writeTracks(out, "camera", cameras, v5);
        out.writeObjectField("sound_effects", sound);
        out.writeObjectField("particle_effects", particle);
        out.writeObjectField("timeline", timeline);
        out.writeEndObject();
    }

    private static boolean hasData(List<BBKeyFrame> frames) {
        for (BBKeyFrame f : frames) {
            if (f.dataPoints() != null && !f.dataPoints().isEmpty()) return true;
        }
        return false;
    }

    private static void writeTracks(JsonGenerator out, String field,
                                    Map<String, Map<String, List<BBKeyFrame>>> tracks, boolean v5) throws IOException {
        out.writeObjectFieldStart(field);
        for (var track : tracks.entrySet()) {
            out.writeObjectFieldStart(track.getKey());
            for (var channel : track.getValue().entrySet()) {
                int fix = !v5 ? 0 : ROTATION.equals(channel.getKey()) ? 1 : POSITION.equals(channel.getKey()) ? 2 : 0;
                out.writeFieldName(channel.getKey());
                writeChannel(out, channel.getValue(), fix);
            }
            out.writeEndObject();
        }
        out.writeEndObject();
    }

    private static void processEffectFrames(BBAnimator animator, ObjectNode sound, ObjectNode particle, ObjectNode timeline) {
        for (BBKeyFrame frame : animator.keyFrames()) {
            if (frame.dataPoints() == null || frame.dataPoints().isEmpty()) continue;
            String timeKey = String.valueOf(frame.time());

            if ("timeline".equalsIgnoreCase(frame.channel())) {
                String script = frame.dataPoints().get(0).script();
                if (script != null && !script.isEmpty()) timeline.put(timeKey, script);
            } else {
                ArrayNode arr = F.arrayNode();
                for (DataPoint dp : frame.dataPoints()) {
                    ObjectNode eff = F.objectNode();
                    eff.put("effect", dp.effect());
                    if ("particle".equalsIgnoreCase(frame.channel()) && dp.locator() != null && !dp.locator().isEmpty()) {
                        eff.put("locator", dp.locator());
                    }
                    arr.add(eff);
                }
                if ("sound".equalsIgnoreCase(frame.channel())) sound.set(timeKey, arr);
                else if ("particle".equalsIgnoreCase(frame.channel())) particle.set(timeKey, arr);
            }
        }
    }

    private static Map<String, List<BBKeyFrame>> sortByChannel(BBAnimator animator) {
        Map<String, List<BBKeyFrame>> map = new LinkedHashMap<>();
        map.put(ROTATION, new ArrayList<>());
        map.put(POSITION, new ArrayList<>());
        map.put(SCALE, new ArrayList<>());
        map.put(FOV, new ArrayList<>());

        if (animator.keyFrames() != null) {
            for (BBKeyFrame kf : animator.keyFrames()) {
                List<BBKeyFrame> list = map.get(kf.channel());
                if (list != null) list.add(kf);
            }
        }
        map.values().forEach(l -> l.sort(Comparator.comparingDouble(BBKeyFrame::time)));
        return map;
    }

    private static void writeChannel(JsonGenerator out, List<BBKeyFrame> frames, int fix) throws IOException {
        if (frames.size() == 1 && Float.compare(frames.get(0).time(), 0.0f) == 0) {
            writeVector(out, frames.get(0).dataPoints().get(0), fix);
            return;
        }

        // Samples and duplicate times may replace earlier keys. Only those channels need a tree.
        for (int i = 0; i < frames.size(); i++) {
            BBKeyFrame f = frames.get(i);
            if ("bezier".equals(f.interpolation()) || (i > 0 && Float.compare(f.time(), frames.get(i - 1).time()) == 0)) {
                ObjectNode tree = F.objectNode();
                for (int j = 0; j < frames.size(); j++) {
                    processKeyFrame(tree, frames.get(j), j == 0 ? null : frames.get(j - 1),
                            j + 1 < frames.size() ? frames.get(j + 1) : null, fix);
                }
                out.writeTree(tree);
                return;
            }
        }

        out.writeStartObject();
        DataPoint held = null;
        for (BBKeyFrame frame : frames) {
            List<DataPoint> points = frame.dataPoints();
            if (points == null || points.isEmpty()) {
                held = null;
                continue;
            }
            out.writeFieldName(Float.toString(frame.time()));
            boolean smooth = "catmullrom".equals(frame.interpolation());
            boolean split = !smooth && points.size() > 1;
            DataPoint pre = split ? points.get(0) : held;
            if (smooth || pre != null) {
                out.writeStartObject();
                if (pre != null) {
                    out.writeFieldName("pre");
                    writeVector(out, pre, fix);
                }
                out.writeFieldName("post");
                writeVector(out, points.get(split ? 1 : 0), fix);
                if (smooth) out.writeStringField("lerp_mode", "catmullrom");
                out.writeEndObject();
            } else {
                writeVector(out, points.get(0), fix);
            }
            held = "step".equals(frame.interpolation()) ? points.get(points.size() - 1) : null;
        }
        out.writeEndObject();
    }

    private static void writeVector(JsonGenerator out, DataPoint point, int fix) throws IOException {
        out.writeStartArray();
        out.writeString(fix == 0 ? point.xAsString() : negate(point.xAsString()));
        out.writeString(fix == 1 ? negate(point.yAsString()) : point.yAsString());
        out.writeString(point.zAsString());
        out.writeEndArray();
    }

    private static void processKeyFrame(ObjectNode target, BBKeyFrame cur, BBKeyFrame prev, BBKeyFrame next, int fix) {
        String interp = cur.interpolation();
        if (interp == null) interp = "linear";
        switch (interp) {
            case "step": handleLinear(target, cur, prev, fix); break;
            case "catmullrom": handleCatmullrom(target, cur, prev, fix); break;
            case "bezier": handleBezier(target, cur, prev, next, fix); break;
            default: handleLinear(target, cur, prev, fix); break;
        }
    }

    private static void handleLinear(ObjectNode target, BBKeyFrame frame, BBKeyFrame prev, int fix) {
        String key = String.valueOf(frame.time());
        List<DataPoint> dp = frame.dataPoints();
        if (dp == null) return;

        boolean prevStep = prev != null && "step".equals(prev.interpolation()) && prev.dataPoints() != null && !prev.dataPoints().isEmpty();

        if (dp.size() == 1) {
            if (prevStep) {
                ObjectNode kf = F.objectNode();
                kf.set("pre", vec3(prev.dataPoints().get(prev.dataPoints().size() - 1), fix));
                kf.set("post", vec3(dp.get(0), fix));
                target.set(key, kf);
            } else {
                target.set(key, vec3(dp.get(0), fix));
            }
        } else if (dp.size() >= 2) {
            ObjectNode kf = F.objectNode();
            kf.set("pre", vec3(dp.get(0), fix));
            kf.set("post", vec3(dp.get(1), fix));
            target.set(key, kf);
        }
    }

    private static void handleCatmullrom(ObjectNode target, BBKeyFrame frame, BBKeyFrame prev, int fix) {
        List<DataPoint> dp = frame.dataPoints();
        if (dp == null || dp.isEmpty()) return;

        boolean prevStep = prev != null && "step".equals(prev.interpolation()) && prev.dataPoints() != null && !prev.dataPoints().isEmpty();

        ObjectNode kf = F.objectNode();
        if (prevStep) kf.set("pre", vec3(prev.dataPoints().get(prev.dataPoints().size() - 1), fix));
        kf.set("post", vec3(dp.get(0), fix));
        kf.put("lerp_mode", "catmullrom");
        target.set(String.valueOf(frame.time()), kf);
    }

    private static void handleBezier(ObjectNode target, BBKeyFrame cur, BBKeyFrame prev, BBKeyFrame next, int fix) {
        List<DataPoint> dp = cur.dataPoints();
        if (dp == null || dp.isEmpty()) return;

        boolean prevStep = prev != null && "step".equals(prev.interpolation()) && prev.dataPoints() != null && !prev.dataPoints().isEmpty();

        if (next != null && next.dataPoints() != null && !next.dataPoints().isEmpty()) {
            float xs = dp.get(0).xAsFloat(), ys = dp.get(0).yAsFloat(), zs = dp.get(0).zAsFloat();
            float xe = next.dataPoints().get(0).xAsFloat(), ye = next.dataPoints().get(0).yAsFloat(), ze = next.dataPoints().get(0).zAsFloat();

            if (fix == 1) { xs = -xs; ys = -ys; xe = -xe; ye = -ye; }
            else if (fix == 2) { xs = -xs; xe = -xe; }

            float[] start = {xs, ys, zs};
            float[] end = {xe, ye, ze};

            Map<String, float[]> samples = BezierConverter.convertBezierKeyframe(
                    cur.time(), next.time(), start, end,
                    cur.bezierRightTime() != null ? cur.bezierRightTime() : new float[]{0, 0, 0},
                    cur.bezierRightValue() != null ? cur.bezierRightValue() : new float[]{0, 0, 0},
                    next.bezierLeftTime() != null ? next.bezierLeftTime() : new float[]{0, 0, 0},
                    next.bezierLeftValue() != null ? next.bezierLeftValue() : new float[]{0, 0, 0}
            );

            String curTimeStr = String.format("%.4f", cur.time());
            for (Map.Entry<String, float[]> entry : samples.entrySet()) {
                ArrayNode val = F.arrayNode().add(entry.getValue()[0]).add(entry.getValue()[1]).add(entry.getValue()[2]);
                if (prevStep && entry.getKey().equals(curTimeStr)) {
                    ObjectNode kf = F.objectNode();
                    kf.set("pre", vec3(prev.dataPoints().get(prev.dataPoints().size() - 1), fix));
                    kf.set("post", val);
                    target.set(entry.getKey(), kf);
                } else {
                    target.set(entry.getKey(), val);
                }
            }
        } else {
            target.set(String.valueOf(cur.time()), vec3(dp.get(0), fix));
        }
    }

    private static ArrayNode vec3(DataPoint point, int fix) {
        if (fix == 1) {
            return F.arrayNode().add(negate(point.xAsString())).add(negate(point.yAsString())).add(point.zAsString());
        } else if (fix == 2) {
            return F.arrayNode().add(negate(point.xAsString())).add(point.yAsString()).add(point.zAsString());
        }
        return F.arrayNode().add(point.xAsString()).add(point.yAsString()).add(point.zAsString());
    }

    private static String negate(String value) {
        if (value == null || value.isEmpty() || "0".equals(value)) return value;
        try {
            double d = Double.parseDouble(value);
            if (d == 0) return "0";
            return value.startsWith("-") ? value.substring(1) : "-" + value;
        } catch (NumberFormatException e) {
            return negateMolang(value);
        }
    }

    private static String negateMolang(String expr) {
        List<String> terms = new ArrayList<>();
        int depth = 0, start = 0;
        for (int i = 0; i < expr.length(); i++) {
            char c = expr.charAt(i);
            if (c == '(') depth++;
            else if (c == ')') depth--;
            else if (depth == 0 && (c == '+' || c == '-') && i > 0) {
                char p = expr.charAt(i - 1);
                if (p != 'e' && p != 'E' && p != '*' && p != '/') {
                    terms.add(expr.substring(start, i));
                    start = i;
                }
            }
        }
        terms.add(expr.substring(start));

        StringBuilder sb = new StringBuilder();
        for (String term : terms) {
            String t = term.trim();
            if (t.isEmpty()) continue;
            if (t.startsWith("-")) {
                sb.append(sb.length() == 0 ? t.substring(1) : "+" + t.substring(1));
            } else if (t.startsWith("+")) {
                sb.append("-").append(t.substring(1));
            } else {
                sb.append("-").append(t);
            }
        }
        return sb.toString();
    }
}
