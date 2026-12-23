package monkeykart.app;

import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.ui.Painter;
import com.jme3.ui.UiElement;
import monkeykart.track.Track;

/** The shape of a track, seen from above. Style sheets call it "track-map". */
final class TrackMap extends UiElement {

    private static final int STEPS = 160;
    private static final ColorRGBA ROAD = new ColorRGBA(1f, 0.92f, 0.71f, 1f);
    private static final ColorRGBA OUTLINE = new ColorRGBA(0.1f, 0.05f, 0.02f, 0.9f);
    private static final ColorRGBA SIDE_ROAD = new ColorRGBA(1f, 0.57f, 0.13f, 1f);

    private Track track;

    TrackMap() {
        super("track-map");
    }

    void setTrack(Track track) {
        this.track = track;
        requestPaint();
    }

    private float[] line(int road, int steps) {
        float[] points = new float[steps * 2];
        Vector3f point = new Vector3f();
        for (int i = 0; i < steps; i++) {
            track.point(track.at(road, i / (float) (road == 0 ? steps : steps - 1)), 0f, point);
            // North is up, so east is on the left when looking down along the track's axes.
            points[i * 2] = -point.x;
            points[i * 2 + 1] = -point.z;
        }
        return points;
    }

    @Override
    protected void paintContent(Painter painter) {
        if (track == null) {
            return;
        }
        float[] main = line(0, STEPS);
        float minX = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE;
        float minY = Float.MAX_VALUE;
        float maxY = -Float.MAX_VALUE;
        for (int i = 0; i < main.length; i += 2) {
            minX = Math.min(minX, main[i]);
            maxX = Math.max(maxX, main[i]);
            minY = Math.min(minY, main[i + 1]);
            maxY = Math.max(maxY, main[i + 1]);
        }
        float margin = 12f;
        float scale = Math.min((getWidth() - 2f * margin) / (maxX - minX), (getHeight() - 2f * margin) / (maxY - minY));
        float x = getWidth() / 2f - (minX + maxX) / 2f * scale;
        float y = getHeight() / 2f - (minY + maxY) / 2f * scale;
        painter.roundCaps(true);
        for (int road = track.sideRoadCount(); road >= 0; road--) {
            float[] points = road == 0 ? main : line(road, STEPS / 3);
            for (int i = 0; i < points.length; i += 2) {
                points[i] = points[i] * scale + x;
                points[i + 1] = points[i + 1] * scale + y;
            }
            boolean closed = road == 0;
            painter.polyline(points, points.length / 2, closed, closed ? 13f : 9f, OUTLINE);
            painter.polyline(points, points.length / 2, closed, closed ? 7f : 4f, closed ? ROAD : SIDE_ROAD);
        }
        painter.roundCaps(false);
    }
}
