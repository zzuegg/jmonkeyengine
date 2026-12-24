package monkeykart.view;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.material.RenderState.BlendFunc;
import com.jme3.material.RenderState.BlendMode;

/**
 * Transparent materials that leave the alpha channel of the picture alone. The sun shadows read the
 * share of ambient light from it, so smoke would otherwise make holes in shadows.
 */
final class Blending {

    private Blending() {
    }

    /** Lets a material cover what is behind it. */
    static void cover(Material material) {
        set(material, BlendFunc.One_Minus_Src_Alpha);
    }

    /** Lets a material add its light to what is behind it. */
    static void glow(Material material) {
        set(material, BlendFunc.One);
    }

    private static void set(Material material, BlendFunc background) {
        RenderState state = material.getAdditionalRenderState();
        state.setBlendMode(BlendMode.Custom);
        state.setCustomBlendFactors(BlendFunc.Src_Alpha, background, BlendFunc.Zero, BlendFunc.One);
    }

    /** Loads a material of the game. */
    static Material load(AssetManager assets, String name) {
        return own(assets.loadMaterial(name));
    }

    /** Lets a material of this game blend the way that suits it. @return the same material */
    static Material own(Material material) {
        switch (material.getMaterialDef().getAssetName()) {
            case "MatDefs/Glow.j3md":
            case "MatDefs/WindStreak.j3md":
            case "MatDefs/Beam.j3md":
                glow(material);
                break;
            case "MatDefs/Lagoon.j3md":
            case "MatDefs/CloudSea.j3md":
            case "MatDefs/BoostPad.j3md":
            case "MatDefs/Steam.j3md":
                cover(material);
                break;
            case "MatDefs/Flame.j3md":
                material.getAdditionalRenderState().setBlendMode(BlendMode.Custom);
                material.getAdditionalRenderState().setCustomBlendFactors(BlendFunc.One,
                        BlendFunc.One_Minus_Src_Alpha, BlendFunc.Zero, BlendFunc.One);
                break;
            case "MatDefs/Mist.j3md":
                // The more it covers, the less of the shadows on the ground below should be seen.
                cover(material);
                material.getAdditionalRenderState().setCustomBlendFactors(BlendFunc.Src_Alpha,
                        BlendFunc.One_Minus_Src_Alpha, BlendFunc.One, BlendFunc.One_Minus_Src_Alpha);
                break;
            default:
                break;
        }
        return material;
    }
}
