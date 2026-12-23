package monkeykart.track;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.jme3.asset.AssetInfo;
import com.jme3.asset.AssetLoader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;

/** Loads .track files through the asset manager as a {@link Track}. */
public final class TrackLoader implements AssetLoader {

    @Override
    public Object load(AssetInfo info) throws IOException {
        try (Reader reader = new InputStreamReader(info.openStream(), StandardCharsets.UTF_8)) {
            return new Track(new Gson().fromJson(reader, TrackDefinition.class));
        } catch (JsonParseException | IllegalArgumentException e) {
            throw new IOException("Invalid track " + info.getKey(), e);
        }
    }
}
