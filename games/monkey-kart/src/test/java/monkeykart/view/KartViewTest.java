package monkeykart.view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.FastMath;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import monkeykart.race.Kart;
import org.junit.jupiter.api.Test;

/** Numbers that turn models have to stay numbers, or the renderer stops. */
public class KartViewTest {

    @Test
    public void aRoundedTimeOfSpinningIsShown() {
        // This is what the longest time becomes on its way to another computer.
        float rounded = Math.round(Kart.SPIN_TIME / 0.002f) * 0.002f;
        assertEquals(FastMath.TWO_PI * 2f, KartView.spin(rounded), 0.001f);
        assertEquals(FastMath.TWO_PI * 2f, KartView.spin(Kart.SPIN_TIME * 1.1f), 0f);
        assertEquals(0f, KartView.spin(0f), 0f);
        assertTrue(KartView.spin(0.5f) > 0f);
    }

    @Test
    public void theGiantBaronKnowsHisMovements() throws IOException {
        String model;
        try (InputStream in = KartViewTest.class.getResourceAsStream("/Models/Monkey/BaronMandrill/BaronMandrill.gltf")) {
            model = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        for (String name : new String[]{CircusView.IDLE, CircusView.LAUGH, CircusView.CHEER, CircusView.WAVE}) {
            assertTrue(model.replace(" ", "").contains("\"name\":\"" + name + "\""), name);
        }
    }
}
