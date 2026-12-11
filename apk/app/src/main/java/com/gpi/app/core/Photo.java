package com.gpi.app.core;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.provider.MediaStore;

import androidx.core.content.FileProvider;

import com.gpi.app.ai.ImageTools;

import java.io.File;
import java.io.InputStream;

/** Photo capture through the system camera app, or import from local storage (SRS 3.4). */
public final class Photo {
    private Photo() {}

    public static final int REQ_CAMERA = 5001, REQ_GALLERY = 5002;
    public static final String AUTHORITY = "com.gpi.app.files";

    public static void camera(Activity a) {
        File f = new File(Paths.images(a), "cap_" + System.currentTimeMillis() + ".jpg");
        Uri u = FileProvider.getUriForFile(a, AUTHORITY, f);
        Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
        i.putExtra(MediaStore.EXTRA_OUTPUT, u);
        i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if (i.resolveActivity(a.getPackageManager()) == null) { Ui.toast(a, "No camera app found on this device."); return; }
        Prefs.put(a, "pending_photo", f.getAbsolutePath());
        a.startActivityForResult(i, REQ_CAMERA);
    }

    public static void gallery(Activity a) {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("image/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        a.startActivityForResult(Intent.createChooser(i, "Select image"), REQ_GALLERY);
    }

    /** Handles onActivityResult. Returns the path of a normalised JPEG (≤1600 px, upright), or null. */
    public static String result(Activity a, int req, int res, Intent data) {
        if (res != Activity.RESULT_OK) return null;
        try {
            File raw;
            if (req == REQ_CAMERA) {
                raw = new File(Prefs.get(a, "pending_photo", ""));
                if (!raw.exists() || raw.length() == 0) return null;
            } else if (req == REQ_GALLERY && data != null && data.getData() != null) {
                raw = new File(Paths.images(a), "imp_" + System.currentTimeMillis() + ".tmp");
                InputStream in = a.getContentResolver().openInputStream(data.getData());
                if (in == null) return null;
                IO.copy(in, raw);
            } else return null;
            Bitmap b = ImageTools.load(raw.getAbsolutePath(), ImageTools.WORK_SIZE);
            if (b == null) { Ui.toast(a, "This file could not be read as an image."); return null; }
            File out = new File(Paths.images(a), "img_" + System.currentTimeMillis() + ".jpg");
            ImageTools.saveJpeg(b, out, 90);
            raw.delete();
            return out.getAbsolutePath();
        } catch (Exception e) {
            Ui.toast(a, "Image error: " + e.getMessage());
            return null;
        }
    }
}
