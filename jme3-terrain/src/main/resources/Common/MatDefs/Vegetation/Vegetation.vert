// VisibilityBuffer places plants with a copy of this in Common/ShaderLib/Visibility.slang. Change both.
#import "Common/ShaderLib/GLSLCompat.glsllib"
// Plants are always instanced.
#ifndef INSTANCING
    #define INSTANCING 1
#endif
#import "Common/ShaderLib/Instancing.glsllib"
#import "Common/MatDefs/Vegetation/Vegetation.glsllib"

// Every pass must place the vertices at exactly the same spot.
invariant gl_Position;

attribute vec3 inPosition;

uniform vec3 g_CameraPosition;
uniform vec2 g_Resolution;

varying vec3 wPosition;
varying vec3 wNormal;

#ifdef IMPOSTOR
    #import "Common/MatDefs/Vegetation/ImpostorFrames.glsllib"
    uniform vec4 m_ImpostorSphere;

    // the position within each of the three nearest pictures, and how it moves with the depth
    varying vec4 impostorFrame0;
    varying vec4 impostorFrame1;
    varying vec4 impostorFrame2;
    varying vec4 impostorCells01;
    varying vec2 impostorCell2;
    varying vec3 impostorWeights;
    varying vec3 impostorAxisX;
    varying vec3 impostorAxisY;
    // from the camera to the vertex
    varying vec3 impostorRay;
    varying float impostorRadius;

    vec4 projectOnFrame(vec2 frame, vec3 position, vec3 ray) {
        vec3 direction = Impostor_getDirection(frame);
        vec3 right;
        vec3 up;
        Impostor_getAxes(direction, right, up);
        float speed = min(dot(ray, direction), -0.05);
        // where the ray meets the plane of the picture
        vec3 hit = position - ray * (dot(position, direction) / speed);
        vec2 shift = vec2(dot(ray, right), dot(ray, up)) / speed;
        return vec4(0.5 + 0.5 * vec2(dot(hit, right), dot(hit, up)), 0.5 * shift);
    }
#else
    attribute vec3 inNormal;
    attribute vec4 inTangent;
    #if defined(BASECOLORMAP) || defined(NORMALMAP) || defined(BLADES) || !defined(SHADOW_CASTER)
        attribute vec2 inTexCoord;
    #endif
    #ifdef BLADES
        attribute vec2 inTexCoord2;
    #endif
#endif
varying vec2 texCoord;
varying vec4 wTangent;

#ifdef VERTEX_COLOR
    attribute vec4 inColor;
#endif
uniform vec4 m_BaseColor;
varying vec4 Color;
#ifdef COLOR_VARIATION
    uniform float m_ColorVariation;
#endif

#ifdef USE_FOG
    varying float fogDistance;
#endif

#ifdef SHADOW_RECEIVER
    #import "Common/ShaderLib/Depth.glsllib"
    #import "Common/MatDefs/Vegetation/ShadowCoordinates.glsllib"
#endif

bool isOrthographic() {
    return g_ProjectionMatrix[3][3] == 1.0;
}

/** Returns the axis of the camera, pointing towards it. */
vec3 getCameraAxis() {
    return vec3(g_ViewMatrix[0][2], g_ViewMatrix[1][2], g_ViewMatrix[2][2]);
}

void main() {
    float density;
    float size = Vegetation_computeFade(density);
    if (size <= 0.0) {
        // Put all vertices at the same spot out of view.
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        wPosition = vec3(0.0);
        wNormal = vec3(0.0, 1.0, 0.0);
        wTangent = vec4(0.0);
        texCoord = vec2(0.0);
        Color = vec4(0.0);
        #ifdef IMPOSTOR
            impostorFrame0 = vec4(0.0);
            impostorFrame1 = vec4(0.0);
            impostorFrame2 = vec4(0.0);
            impostorCells01 = vec4(0.0);
            impostorCell2 = vec2(0.0);
            impostorWeights = vec3(0.0);
            impostorAxisX = vec3(0.0);
            impostorAxisY = vec3(0.0);
            impostorRay = vec3(0.0);
            impostorRadius = 0.0;
        #endif
        #if defined(WIND) && defined(MOTION_VECTORS)
            windMotion = vec3(0.0);
        #endif
        #ifdef USE_FOG
            fogDistance = 0.0;
        #endif
        #ifdef SHADOW_RECEIVER
            Shadow_setCoordinates(vec4(0.0, 0.0, 0.0, 1.0), vec3(0.0, 1.0, 0.0), 0.0);
        #endif
        return;
    }

    vec3 origin = Vegetation_origin;
    float scale = Vegetation_scale;
    mat3 rotation = mat3(inInstanceData[0].xyz, inInstanceData[1].xyz, inInstanceData[2].xyz)
            * (1.0 / scale);
    vec3 position;

    #ifdef IMPOSTOR
        // the quad, facing the camera
        vec3 center = origin + rotation * m_ImpostorSphere.xyz * (scale * size);
        float radius = m_ImpostorSphere.w * scale * size;
        vec3 toCamera = isOrthographic() ? getCameraAxis() : normalize(g_CameraPosition - center);
        vec3 right;
        vec3 up;
        Impostor_getAxes(toCamera, right, up);
        vec3 corner = right * inPosition.x + up * inPosition.y;
        position = center + corner * radius;

        // Everything else happens in the space of the model, with a radius of 1.
        vec3 localCorner = corner * rotation;
        vec3 localToCamera = toCamera * rotation;
        vec3 ray = isOrthographic() ? -localToCamera
                : normalize((position - g_CameraPosition) * rotation);

        // From below, the model looks as it does from the side.
        vec3 view = vec3(localToCamera.x, max(localToCamera.y, 0.0), localToCamera.z);
        view /= max(abs(view.x) + view.y + abs(view.z), 1e-4);
        vec2 grid = (0.5 + 0.5 * vec2(view.x + view.z, view.x - view.z)) * (m_ImpostorFrames - 1.0);
        vec2 cell = clamp(floor(grid), vec2(0.0), vec2(m_ImpostorFrames - 2.0));
        vec2 f = clamp(grid - cell, 0.0, 1.0);
        vec2 cell1 = cell + vec2(1.0);
        vec2 cell2 = cell + (f.x > f.y ? vec2(1.0, 0.0) : vec2(0.0, 1.0));
        impostorWeights = vec3(1.0 - max(f.x, f.y), min(f.x, f.y), abs(f.x - f.y));
        impostorCells01 = vec4(cell, cell1);
        impostorCell2 = cell2;
        impostorFrame0 = projectOnFrame(cell, localCorner, ray);
        impostorFrame1 = projectOnFrame(cell1, localCorner, ray);
        impostorFrame2 = projectOnFrame(cell2, localCorner, ray);

        impostorAxisX = rotation[0];
        impostorAxisY = rotation[1];
        impostorRay = isOrthographic() ? -toCamera : position - g_CameraPosition;
        impostorRadius = radius;
        wNormal = toCamera;
        wTangent = vec4(0.0);
        texCoord = vec2(0.0);

        vec3 relative = position - origin;
        #ifdef WIND
            Vegetation_applyWind(relative, vec3(0.0));
        #endif
        position = origin + relative;
    #else
        vec3 modelPosition = inPosition;
        vec3 normal = inNormal;
        #ifdef BLADES
            // Fewer blades must cover the same area. Those thinner than a pixel would flicker.
            float width = clamp(inversesqrt(max(density, 0.01)), 1.0, 3.5);
            if (!isOrthographic()) {
                float pixel = 2.0 * distance(g_CameraPosition, origin)
                        / (g_ProjectionMatrix[1][1] * g_Resolution.y);
                width = max(width, min(0.6 * pixel / (inTexCoord2.y * scale), 5.0));
            }
            modelPosition += inTangent.xyz * (inTexCoord2.x * (width - 1.0));
        #endif
        vec3 relative = rotation * modelPosition * (scale * size);
        // The scale is the same along all axes, except for grass on a slope, which gets the
        // normal of the ground anyway.
        wNormal = rotation * normal;
        #ifdef BLADES
            vec3 toCamera = g_CameraPosition - origin - relative;
            wNormal = dot(wNormal, toCamera) < 0.0 ? -wNormal : wNormal;
            // In the distance, single blades are too small to be lit one by one.
            float calm = 0.65 + 0.3 * (1.0 - density);
            wNormal = mix(normalize(wNormal), Vegetation_getGroundNormal(), calm);
        #endif
        wNormal = normalize(wNormal);
        wTangent = vec4(rotation * inTangent.xyz, inTangent.w);
        #ifdef WIND
            Vegetation_applyWind(relative, wNormal);
        #endif
        position = origin + relative;
        #if defined(BASECOLORMAP) || defined(NORMALMAP) || defined(BLADES) || !defined(SHADOW_CASTER)
            texCoord = inTexCoord;
        #else
            texCoord = vec2(0.0);
        #endif
    #endif

    wPosition = position;
    gl_Position = g_ViewProjectionMatrix * vec4(position, 1.0);

    Color = m_BaseColor;
    #ifdef VERTEX_COLOR
        Color *= inColor;
    #endif
    #ifdef COLOR_VARIATION
        // Some plants are brighter, and some more yellow than others.
        float brightness = fract(Vegetation_rank * 61.0) - 0.5;
        float hue = fract(Vegetation_rank * 137.0) - 0.5;
        Color.rgb *= max(vec3(0.0), 1.0
                + m_ColorVariation * (vec3(1.0) * brightness + vec3(1.4, 0.3, -0.8) * hue));
    #endif
    #ifdef USE_FOG
        fogDistance = distance(g_CameraPosition, position);
    #endif
    #ifdef SHADOW_RECEIVER
        Shadow_setCoordinates(vec4(position, 1.0), wNormal, Depth_toOrdinaryClipZ(gl_Position));
    #endif
}
