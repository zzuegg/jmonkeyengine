/**
 * Turns the surface of the PBRLighting material into what the G-buffer holds.
 */
module PbrGBuffer;

import Common.ShaderLib.GBuffer;
import Common.ShaderLib.PbrLighting;

public GBufferSurface toGBuffer(PbrSurface surface) {
    GBufferSurface result = GBufferSurface(surface.normal);
#ifdef SPECGLOSSPIPELINE
    result.setDiffuseAndSpecular(surface.getDiffuseColor(), surface.getSpecularColor());
#else
    result.baseColor = surface.albedo;
    result.metallic = surface.metallic;
#endif
    result.occlusion = surface.occlusion;
    result.emission = surface.emission + surface.bakedLight * surface.getDiffuseColor();
    result.roughness = sqrt(saturate(getFilteredAlpha(surface)));
    return result;
}
