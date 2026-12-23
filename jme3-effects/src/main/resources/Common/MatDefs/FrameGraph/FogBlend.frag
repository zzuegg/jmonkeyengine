#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/FrameGraph/FogCells.glsllib"

// Averages the cells of the fog over time.

uniform sampler2D m_Texture;
#ifdef HISTORY
    uniform sampler2D m_History;
#endif

// The part of the newest frame.
const float NEWEST = 0.07;
// The same where the light of a lamp changes.
const float NEWEST_CHANGING = 0.6;
// The same where only the shadows change. Animated objects do that all the time, and noise
// would be easier to see than shadows that are a little late.
const float NEWEST_CHANGING_SHADOWS = 0.35;
// How far the history can be from the newest frame, relative to how much the cells around vary.
const float CLAMP_DEVIATIONS = 1.25;
const float CLAMP_MIN = 0.03;

void main() {
    ivec3 cell = FogCells_getCell();
    vec4 color = texelFetch(m_Texture, ivec2(gl_FragCoord.xy), 0);
    #ifdef HISTORY
        ivec3 last = ivec3(m_FogGridData[0].xyz) - 1;
        vec3 previous;
        vec3 position = FogCells_getPosition(vec3(cell) + 0.5);
        if (cell.z <= last.z && FogCells_getPrevious(position, previous)) {
            vec4 sum = color;
            vec4 squares = color * color;
            for (int i = 0; i < 6; i++) {
                ivec3 offset = ivec3(0);
                offset[i / 2] = (i % 2) * 2 - 1;
                vec4 value = texelFetch(m_Texture, FogCells_getTexel(clamp(cell + offset, ivec3(0), last)), 0);
                sum += value;
                squares += value * value;
            }
            vec4 mean = sum / 7.0;
            vec4 range = CLAMP_DEVIATIONS * sqrt(max(squares / 7.0 - mean * mean, vec4(0.0))) + CLAMP_MIN * mean;

            float slice = clamp(previous.z - 0.5, 0.0, float(last.z));
            float first = min(floor(slice), float(last.z) - 1.0);
            vec4 history = mix(FogGrid_read(m_History, previous.xy, first),
                    FogGrid_read(m_History, previous.xy, first + 1.0), slice - first);
            if (any(isnan(history)) || any(isinf(history))) {
                history = color;
            }
            history = clamp(history, mean - range, mean + range);
            int change = FogCells_getChange(position);
            color = mix(history, color,
                    change == 2 ? NEWEST_CHANGING : change == 1 ? NEWEST_CHANGING_SHADOWS : NEWEST);
        }
    #endif
    gl_FragColor = color;
}
