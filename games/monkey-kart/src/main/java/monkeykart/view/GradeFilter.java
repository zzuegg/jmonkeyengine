package monkeykart.view;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.post.Filter;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;

/** Deepens shadows and colors, after tone mapping. */
public final class GradeFilter extends Filter {

    private final float contrast;
    private final float saturation;
    private float turn = 1f;

    /**
     * @param contrast 1 changes nothing, more makes dark parts darker
     * @param saturation 1 changes nothing, more makes colors stronger
     */
    public GradeFilter(float contrast, float saturation) {
        super("Grade");
        this.contrast = contrast;
        this.saturation = saturation;
    }

    @Override
    protected void initFilter(AssetManager assets, RenderManager renderManager, ViewPort viewPort, int w, int h) {
        material = new Material(assets, "MatDefs/Grade.j3md");
        material.setFloat("Contrast", contrast);
        material.setFloat("Saturation", saturation);
        material.setFloat("Turn", turn);
    }

    /** Turns the picture around its upright middle. @param turn from 1 as usual to -1 mirrored */
    public void setTurn(float turn) {
        if (turn != this.turn) {
            this.turn = turn;
            if (material != null) {
                material.setFloat("Turn", turn);
            }
        }
    }

    @Override
    protected Material getMaterial() {
        return material;
    }
}
