package org.jmonkeyengine.games.shared.tools;

import com.jme3.asset.AssetManager;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.asset.TextureKey;
import com.jme3.asset.plugins.FileLocator;
import com.jme3.ktx.TextureCompressor;
import com.jme3.texture.Image;
import com.jme3.texture.image.ColorSpace;
import com.jme3.texture.plugins.AWTLoader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

/**
 * Replaces the large surface textures, &lt;Name&gt;_Color.png, &lt;Name&gt;_Surface.png and &lt;Name&gt;Detail.png, by KTX2
 * files. They need half of the space, a quarter of the graphics memory, and bring their mipmaps along. Run it after the art scripts, which write
 * PNG files. Small pictures, and those with sharp edges such as icons, stay PNG files.
 *
 * <p>Arguments: folders.
 */
public final class CompressTextures {

    private CompressTextures() {
    }

    public static void main(String[] args) throws IOException {
        long before = 0;
        long after = 0;
        for (String arg : args) {
            AssetManager assets = new DesktopAssetManager();
            assets.registerLoader(AWTLoader.class, "png");
            assets.registerLocator(arg, FileLocator.class);
            Path folder = Path.of(arg);
            List<Path> files;
            try (Stream<Path> all = Files.walk(folder)) {
                files = all.filter(f -> f.toString().matches(".*(_Color|_Surface|Detail)\\.png")).sorted().toList();
            }
            for (Path file : files) {
                boolean color = file.toString().endsWith("_Color.png");
                Image image = assets.loadTexture(new TextureKey(folder.relativize(file).toString().replace('\\', '/'))).getImage();
                image.setColorSpace(color ? ColorSpace.sRGB : ColorSpace.Linear);
                TextureCompressor compressor = new TextureCompressor();
                compressor.setTiling(true);
                compressor.setEffort(3);
                compressor.setRateDistortion(1);
                compressor.setZstdLevel(22);
                byte[] result = compressor.compress(image);
                before += Files.size(file);
                after += result.length;
                Files.write(Path.of(file.toString().replace(".png", ".ktx2")), result);
                Files.delete(file);
            }
        }
        System.out.printf("%.1f MB before, %.1f MB after%n", before / 1e6, after / 1e6);
    }
}
