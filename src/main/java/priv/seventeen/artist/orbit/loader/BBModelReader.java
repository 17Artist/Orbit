package priv.seventeen.artist.orbit.loader;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import priv.seventeen.artist.orbit.loader.component.*;

import java.io.IOException;
import java.io.InputStream;
import java.util.*;

public class BBModelReader {

    private final ObjectMapper mapper;

    public BBModelReader() {
        this.mapper = new ObjectMapper();
        this.mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    }

    public BBModel read(InputStream inputStream) throws IOException {
        BBModel model = mapper.readValue(inputStream, BBModel.class);
        postProcessV5Groups(model);
        return model;
    }

    public BBModel read(String json) throws IOException {
        BBModel model = mapper.readValue(json, BBModel.class);
        postProcessV5Groups(model);
        return model;
    }

    private void postProcessV5Groups(BBModel model) {
        if (!model.hasGroups() || model.outliner() == null) return;

        Map<UUID, BBGroup> groupMap = new HashMap<>();
        for (var group : model.groups()) {
            groupMap.put(group.uniqueId(), group);
        }

        model.outliner().replaceAll(outliner -> fillOutlinerFromGroups(outliner, groupMap));
    }

    private Outliner fillOutlinerFromGroups(Outliner outliner, Map<UUID, BBGroup> groupMap) {
        // 叶子元素引用（无 name 且无 children）保持为 redirection，用于指向 elements[] 中的 cube/mesh/locator
        if (outliner.isRedirection() && outliner.children().isEmpty()) return outliner;

        var group = outliner.name() == null ? groupMap.get(outliner.uniqueId()) : null;
        var filled = group != null ? outliner.fillFromGroup(group) : outliner;

        filled.children().replaceAll(outliner1 -> fillOutlinerFromGroups(outliner1, groupMap));
        return filled;
    }
}
