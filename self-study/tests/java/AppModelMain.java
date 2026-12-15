import android.graphics.Bitmap;

import com.gpi.app.ai.GpiLiteModel;
import com.gpi.app.ai.ModelRegistry;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.StreamTokenizer;
import java.nio.file.Files;
import java.util.List;
import java.util.Locale;

/** Loads a model folder with the app's GpiLiteModel and classifies raw images: prints label=prob per image. */
public class AppModelMain {
    public static void main(String[] a) throws Exception {
        File dir = new File(a[1]);
        JSONObject meta = new JSONObject(new String(Files.readAllBytes(new File(dir, "metadata.json").toPath()), "UTF-8"));
        GpiLiteModel m = GpiLiteModel.load(new File(dir, "model.gpim"), meta.getString("type"), meta, a.length > 2);
        StreamTokenizer t = new StreamTokenizer(new BufferedReader(new FileReader(a[0])));
        t.resetSyntax(); t.wordChars('!', '~'); t.whitespaceChars(0, ' ');
        t.nextToken();
        int n = Integer.parseInt(t.sval);
        StringBuilder sb = new StringBuilder();
        sb.append(m.versionLabel()).append('\n');
        for (int c = 0; c < n; c++) {
            t.nextToken(); int w = Integer.parseInt(t.sval);
            t.nextToken(); int h = Integer.parseInt(t.sval);
            int[] px = new int[w * h];
            for (int i = 0; i < px.length; i++) { t.nextToken(); px[i] = Integer.parseInt(t.sval); }
            List<ModelRegistry.Prediction> p = m.classify(new Bitmap(w, h, px));
            sb.append(m.level(p)).append(" |");
            for (ModelRegistry.Prediction x : p) sb.append(String.format(Locale.US, " %s=%.9f", x.label, x.confidence));
            sb.append(" | ").append(m.title(p.get(0).label)).append('\n');
        }
        System.out.print(sb);
    }
}
