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
        Material material = assets.loadMaterial(name);
        switch (material.getMaterialDef().getAssetName()) {
            case "MatDefs/Glow.j3md":
                glow(material);
                break;
            case "MatDefs/Lagoon.j3md":
            case "MatDefs/BoostPad.j3md":
                cover(material);
                break;
            default:
                break;
        }
        return material;
    }
}
