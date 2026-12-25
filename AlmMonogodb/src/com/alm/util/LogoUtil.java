package com.alm.util;

import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;

/**
 * LogoUtil — loads the SALMS logo from classpath (JAR) or filesystem (IDE run).
 * Cached after first load. Returns an ImageView ready to insert in any layout.
 */
public final class LogoUtil {

    private static Image cachedLogo;

    private LogoUtil() {}

    /** Returns an ImageView of the logo scaled to the given size (square). */
    public static ImageView loadLogo(double size) {
        Image img = getImage();
        if (img == null) return new ImageView(); // silent fallback
        ImageView iv = new ImageView(img);
        iv.setFitWidth(size);
        iv.setFitHeight(size);
        iv.setPreserveRatio(true);
        iv.setSmooth(true);
        return iv;
    }

    private static synchronized Image getImage() {
        if (cachedLogo != null) return cachedLogo;
        try {
            // 1. Classpath (running from bin/ or JAR)
            InputStream is = LogoUtil.class.getResourceAsStream("/com/alm/assets/logo.png");
            // 2. File-system fallback (Eclipse "Run" from project root)
            if (is == null) {
                File f = new File("src/com/alm/assets/logo.png");
                if (f.exists()) is = new FileInputStream(f);
            }
            if (is != null) {
                cachedLogo = new Image(is);
                return cachedLogo;
            }
        } catch (Exception e) {
            System.err.println("[LogoUtil] Logo not found: " + e.getMessage());
        }
        return null;
    }
}
