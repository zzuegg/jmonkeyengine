package monkeykart.view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SpringTest {

    @Test
    void comesToRestAtAnyFrameRate() {
        for (float tpf : new float[] {0.001f, 1f / 60f, 0.1f, 0.4f, 3f}) {
            Spring spring = new Spring(260f, 13f);
            spring.push(-1.6f);
            float largest = 0f;
            for (float time = 0f; time < 3f; time += tpf) {
                spring.update(tpf, 0f);
                largest = Math.max(largest, Math.abs(spring.value()));
            }
            assertTrue(largest < 0.12f, "swings by " + largest + " with frames of " + tpf + " s");
            assertEquals(0f, spring.value(), 1e-3f);
        }
    }
}
