#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Parallax.glsllib"
#import "Common/ShaderLib/Optics.glsllib"
#ifndef VERTEX_LIGHTING
    #import "Common/ShaderLib/BlinnPhongLighting.glsllib"
    #import "Common/ShaderLib/Lighting.glsllib"
#endif

// The clusters are found for each pixel.
#if defined(CLUSTERED_LIGHTS) && !defined(VERTEX_LIGHTING)
    #define USE_CLUSTERS
    #import "Common/ShaderLib/ClusteredLights.glsllib"
    #import "Common/ShaderLib/AreaLights.glsllib"
    #ifdef LAMP_SHADOWS
        #import "Common/ShaderLib/LampShadows.glsllib"
        #ifdef AREA_LIGHTS
            #import "Common/ShaderLib/AreaShadows.glsllib"
        #endif
    #endif
#endif

#if defined(GLOBAL_ILLUMINATION) && !defined(VERTEX_LIGHTING)
    #define USE_BOUNCED_LIGHT
    #import "Common/ShaderLib/GlobalIllumination.glsllib"
    varying vec3 ambientColor;
#endif

#if defined(USE_FOG) || defined(USE_CLUSTERS) || defined(FOG_GRID) || defined(USE_BOUNCED_LIGHT)
    uniform bool g_IsFirstLightPass;
#endif
// fog - jayfella
#ifdef USE_FOG
    #import "Common/ShaderLib/MaterialFog.glsllib"
#endif 
#ifdef FOG_GRID
    #import "Common/ShaderLib/FogGrid.glsllib"
#endif

#ifdef HSV_OFFSET
    #import "Common/ShaderLib/HSVUtils.glsllib"
    uniform vec3 m_HSVOffset;
#endif

varying vec2 texCoord;
#ifdef SEPARATE_TEXCOORD
  varying vec2 texCoord2;
#endif

varying vec3 AmbientSum;
varying vec4 DiffuseSum;
varying vec3 SpecularSum;

#ifndef VERTEX_LIGHTING
    uniform vec4 g_LightData[NB_LIGHTS];
    uniform int g_LightCount;
    varying vec3 vPos; 
    // Definitions of games may use this file with a vertex shader of their own, without the define.
    #ifdef MESH_VARYINGS
        // Negative if the scale mirrors the object, which swaps the front and back of its triangles.
        varying float vMirrored;
    #endif
#endif

#ifdef DIFFUSEMAP
  uniform sampler2D m_DiffuseMap;
#endif

#ifdef SPECULARMAP
  uniform sampler2D m_SpecularMap;
#endif

#ifdef PARALLAXMAP
  uniform sampler2D m_ParallaxMap;  
#endif
#if (defined(PARALLAXMAP) || (defined(NORMALMAP_PARALLAX) && defined(NORMALMAP))) && !defined(VERTEX_LIGHTING) 
    uniform float m_ParallaxHeight;
#endif

#ifdef LIGHTMAP
  uniform sampler2D m_LightMap;
#endif
  
#ifdef NORMALMAP
  uniform sampler2D m_NormalMap;   
#endif
#if defined(NORMALMAP) || defined(PARALLAXMAP)
  varying vec4 vTangent;
#endif
varying vec3 vNormal;

#ifdef ALPHAMAP
  uniform sampler2D m_AlphaMap;
#endif

#ifdef COLORRAMP
  uniform sampler2D m_ColorRamp;
#endif

uniform float m_AlphaDiscardThreshold;

#ifndef VERTEX_LIGHTING
uniform float m_Shininess;

    #ifdef USE_REFLECTION 
        uniform float m_ReflectionPower;
        uniform float m_ReflectionIntensity;
        varying vec4 refVec;

        uniform ENVMAP m_EnvMap;
    #endif
#endif

#ifndef NORMAL_TYPE
  #define NORMAL_TYPE -1.0
#endif

#if defined(SUN_SHADOWS) && !defined(VERTEX_LIGHTING)
    #import "Common/ShaderLib/SunShadows.glsllib"
    varying vec3 sunShadowPosition;
    varying vec3 sunShadowNormal;
#endif

uniform mat4 g_ViewMatrix;
uniform mat4 g_ViewProjectionMatrix;
#import "Common/ShaderLib/ViewDirection.glsllib"

void main(){
    #if !defined(VERTEX_LIGHTING)
        #ifdef MESH_VARYINGS
            bool isFrontFace = gl_FrontFacing == (vMirrored > 0.0);
        #else
            bool isFrontFace = gl_FrontFacing;
        #endif
        vec3 toCamera = ViewDirection_isParallel(g_ViewProjectionMatrix) ? vec3(0.0, 0.0, 1.0) : -vPos.xyz;
        #if defined(NORMALMAP) || defined(PARALLAXMAP)
            vec3 tbnNormal = normalize(vNormal.xyz);
            vec3 tbnTangent = vTangent.xyz - tbnNormal * dot(vTangent.xyz, tbnNormal);
            // Large objects have short tangents.
            float tangentLength = length(tbnTangent);
            bool hasTangents = tangentLength > 0.0001 * length(vTangent.xyz);
            vec3 meshNormal = isFrontFace ? tbnNormal : -tbnNormal;
            // Without tangents, the lighting stays in view space and uses the normal of the mesh.
            mat3 tbnMat = mat3(1.0);
            vec3 tangentViewDir = vec3(0.0, 0.0, 1.0);
            if (hasTangents)
            {
                tbnTangent /= tangentLength;
                tbnMat = mat3(tbnTangent, cross(tbnNormal, tbnTangent) * vTangent.w, meshNormal);
                tangentViewDir = normalize(toCamera * tbnMat);
            }
        #endif
        #if defined(NORMALMAP)
            vec3 viewDir = hasTangents ? tangentViewDir : normalize(toCamera);
        #else
            vec3 viewDir = normalize(toCamera);
        #endif
    #endif

    vec2 newTexCoord;
     
    #if (defined(PARALLAXMAP) || (defined(NORMALMAP_PARALLAX) && defined(NORMALMAP))) && !defined(VERTEX_LIGHTING) 
     
       #ifdef STEEP_PARALLAX
           #ifdef NORMALMAP_PARALLAX
               //parallax map is stored in the alpha channel of the normal map         
               newTexCoord = steepParallaxOffset(m_NormalMap, tangentViewDir, texCoord, m_ParallaxHeight);
           #else
               //parallax map is a texture
               newTexCoord = steepParallaxOffset(m_ParallaxMap, tangentViewDir, texCoord, m_ParallaxHeight);         
           #endif
       #else
           #ifdef NORMALMAP_PARALLAX
               //parallax map is stored in the alpha channel of the normal map         
               newTexCoord = classicParallaxOffset(m_NormalMap, tangentViewDir, texCoord, m_ParallaxHeight);
           #else
               //parallax map is a texture
               newTexCoord = classicParallaxOffset(m_ParallaxMap, tangentViewDir, texCoord, m_ParallaxHeight);
           #endif
       #endif
    #else
       newTexCoord = texCoord;    
    #endif
    
   #ifdef DIFFUSEMAP
      vec4 diffuseColor = texture2D(m_DiffuseMap, newTexCoord);
    #else
      vec4 diffuseColor = vec4(1.0);
    #endif

    #ifdef HSV_OFFSET
        diffuseColor.rgb = alterColorWithHsvOffset(diffuseColor.rgb, m_HSVOffset);
    #endif

    float alpha = DiffuseSum.a * diffuseColor.a;

    #ifdef ALPHAMAP
       alpha = alpha * texture2D(m_AlphaMap, newTexCoord).r;
    #endif

    #ifdef DISCARD_ALPHA
        if(alpha < m_AlphaDiscardThreshold){
            discard;
        }
    #endif
 
    // ***********************
    // Read from textures
    // ***********************
    #if defined(NORMALMAP) && !defined(VERTEX_LIGHTING)
      vec4 normalHeight = texture2D(m_NormalMap, newTexCoord);
      vec3 normal = normalize((normalHeight.xyz * vec3(2.0, NORMAL_TYPE * 2.0 ,2.0) - vec3(1.0, NORMAL_TYPE * 1.0,1.0)));
      if (!hasTangents)
      {
          normal = meshNormal;
      }
    #elif !defined(VERTEX_LIGHTING)
      vec3 normal = normalize(vNormal); 

      if (!isFrontFace)
      {
          normal = -normal;
      }           
    #endif

    #ifdef SPECULARMAP
      vec4 specularColor = texture2D(m_SpecularMap, newTexCoord);
    #else
      vec4 specularColor = vec4(1.0);
    #endif

    #ifdef LIGHTMAP
       vec3 lightMapColor;
       #ifdef SEPARATE_TEXCOORD
          lightMapColor = texture2D(m_LightMap, texCoord2).rgb;
       #else
          lightMapColor = texture2D(m_LightMap, texCoord).rgb;
       #endif
       specularColor.rgb *= lightMapColor;
       diffuseColor.rgb  *= lightMapColor;
    #endif

    #ifdef VERTEX_LIGHTING
        gl_FragColor.rgb = AmbientSum.rgb  * diffuseColor.rgb 
                         + DiffuseSum.rgb  * diffuseColor.rgb
                         + SpecularSum.rgb * specularColor.rgb;                         
    #else       
        
        int i = 0;
        gl_FragColor.rgb = AmbientSum * diffuseColor.rgb;
        #ifdef USE_BOUNCED_LIGHT
            if (g_IsFirstLightPass) {
                #ifdef NORMALMAP
                    vec3 bouncedNormal = normalize(tbnMat * normal);
                #else
                    vec3 bouncedNormal = normal;
                #endif
                // The light is in the world, but the rest is in the space of the view.
                mat3 toView = mat3(g_ViewMatrix);
                vec4 bounced = GlobalIllumination_sampleRelative(vPos * toView, bouncedNormal * toView,
                        normalize(toCamera) * toView);
                // The ambient light stands for the light that the grid knows better.
                gl_FragColor.rgb = mix(gl_FragColor.rgb, bounced.rgb * ambientColor * diffuseColor.rgb, bounced.a);
            }
        #endif

        #ifdef USE_REFLECTION
             vec4 refColor = Optics_GetEnvColor(m_EnvMap, refVec.xyz);
        #endif

        #ifdef USE_CLUSTERS
        ClusterRange clusterLights = ClusteredLights_find(vPos);
        int lightCount = g_LightCount + (g_IsFirstLightPass ? clusterLights.count : 0);
        for (int i = 0; i < lightCount; i++) {
            vec4 lightColor;
            vec4 lightData1;
            vec4 lightData2;
            int shadowMap = 0;
            #ifdef AREA_LIGHTS
                AreaLight area;
                if (i >= g_LightCount
                        && AreaLights_read(ClusteredLights_getIndex(clusterLights, i - g_LightCount), area)) {
                    #ifdef NORMALMAP
                        vec3 areaNormal = normalize(tbnMat * normal);
                    #else
                        vec3 areaNormal = normal;
                    #endif
                    // The width of the highlight is the same as with physical light models.
                    float areaRoughness = pow(2.0 / (max(m_Shininess, 0.0) + 2.0), 0.25);
                    AreaLight areaInView = area;
                    AreaLights_toView(areaInView, g_ViewMatrix);
                    vec3 areaDiffuse;
                    vec3 areaSpecular;
                    AreaLights_shade(areaInView, vPos, areaNormal, normalize(toCamera),
                            DiffuseSum.rgb * diffuseColor.rgb,
                            m_Shininess > 1.0 ? SpecularSum * specularColor.rgb : vec3(0.0), 0.0,
                            areaRoughness, areaDiffuse, areaSpecular);
                    #ifdef LAMP_SHADOWS
                        if (any(greaterThan(areaDiffuse + areaSpecular, vec3(0.0)))) {
                            // The maps are in the world.
                            mat3 toView = mat3(g_ViewMatrix);
                            vec2 areaLit = AreaShadows_getLight(area, (vPos - g_ViewMatrix[3].xyz) * toView,
                                    normalize(isFrontFace ? vNormal : -vNormal) * toView, areaNormal * toView,
                                    normalize(toCamera) * toView, areaRoughness, 0.0);
                            areaDiffuse *= areaLit.x;
                            areaSpecular *= areaLit.y;
                        }
                    #endif
                    gl_FragColor.rgb += areaDiffuse + areaSpecular;
                    continue;
                }
            #endif
            if (i < g_LightCount) {
                lightColor = g_LightData[i * 3];
                lightData1 = g_LightData[i * 3 + 1];
                lightData2 = g_LightData[i * 3 + 2];
            } else {
                ClusteredLights_read(ClusteredLights_getIndex(clusterLights, i - g_LightCount),
                        lightColor, lightData1, lightData2, shadowMap);
                // These are in the world, but the others are relative to the camera.
                lightData1.xyz = (g_ViewMatrix * vec4(lightData1.xyz, 1.0)).xyz;
                lightData2.xyz = (g_ViewMatrix * vec4(lightData2.xyz, 0.0)).xyz;
            }
        #else
        for( int i = 0;i < NB_LIGHTS; i+=3){
            #if (defined(GL_ES) && __VERSION__ >= 300) || (!defined(GL_ES) && __VERSION__ >= 150)
            if(i >= g_LightCount * 3){
                break;
            }
            #endif
            vec4 lightColor = g_LightData[i];
            vec4 lightData1 = g_LightData[i+1];                
            vec4 lightData2 = g_LightData[i+2];
        #endif
            vec4 lightDir;
            vec3 lightVec;            
            lightComputeDir(vPos, lightColor.w, lightData1, lightDir,lightVec);

            float spotFallOff = 1.0;
            #if __VERSION__ >= 110
                // allow use of control flow
            if(lightColor.w > 1.0){
            #endif
                spotFallOff =  computeSpotFalloff(lightData2, lightVec);
            #if __VERSION__ >= 110
            }
            #endif
         
            #ifdef NORMALMAP         
                //Normal map -> lighting is computed in tangent space
                lightDir.xyz = normalize(lightDir.xyz * tbnMat);                
            #else
                //no Normal map -> lighting is computed in view space
                lightDir.xyz = normalize(lightDir.xyz);                
            #endif

            vec2 light = computeLighting(normal, viewDir, lightDir.xyz, lightDir.w * spotFallOff , m_Shininess);
            #ifdef SUN_SHADOWS
                // The lights are in the space of the view.
                light *= SunShadows_getLight(lightColor.w, lightData1.xyz * mat3(g_ViewMatrix),
                        sunShadowPosition, sunShadowNormal);
            #endif

            #if defined(USE_CLUSTERS) && defined(LAMP_SHADOWS)
                if (shadowMap > 0 && lightDir.w * spotFallOff > 0.0) {
                    light *= LampShadows_getLight(shadowMap, (vPos - lightData1.xyz) * mat3(g_ViewMatrix),
                            normalize(vNormal) * mat3(g_ViewMatrix), 0.0);
                }
            #endif

            // Workaround, since it is not possible to modify varying variables
            vec4 SpecularSum2 = vec4(SpecularSum, 1.0);
            // Each light must start from the color of the material, not from
            // the reflection that the previous light has added.
            vec4 specularColor2 = specularColor;
            #ifdef USE_REFLECTION                    
                 // Interpolate light specularity toward reflection color
                 // Multiply result by specular map
                 specularColor2 = mix(SpecularSum2 * light.y, refColor, refVec.w) * specularColor;

                 SpecularSum2 = vec4(1.0);
                 light.y = 1.0;
            #endif

            vec3 DiffuseSum2 = DiffuseSum.rgb;
            #ifdef COLORRAMP
               DiffuseSum2.rgb  *= texture2D(m_ColorRamp, vec2(light.x, 0.0)).rgb;
               SpecularSum2.rgb *= texture2D(m_ColorRamp, vec2(light.y, 0.0)).rgb;
               light.xy = vec2(1.0);
            #endif

            gl_FragColor.rgb += DiffuseSum2.rgb   * lightColor.rgb * diffuseColor.rgb  * vec3(light.x) +
                                SpecularSum2.rgb * lightColor.rgb * specularColor2.rgb * vec3(light.y);
        }
           
     #endif

    // add fog after the lighting because shadows will cause the fog to darken
    // which just results in the geometry looking like it's changed color
    #ifdef USE_FOG
        gl_FragColor = MaterialFog_calculateFogColor(vec4(gl_FragColor), g_IsFirstLightPass);
    #endif

    gl_FragColor.a = alpha;
    #ifdef FOG_GRID
        gl_FragColor = FogGrid_apply(vec4(gl_FragColor), g_IsFirstLightPass, true);
    #endif
}
