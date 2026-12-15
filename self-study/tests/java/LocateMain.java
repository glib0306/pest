import com.gpi.app.ai.GpiLiteLocator;
import com.gpi.app.ai.GpiLiteModel;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.StreamTokenizer;
import java.nio.file.Files;
import java.util.Locale;

/** Runs the app's sliding-window localiser on raw images at the working size: one line per region. */
public class LocateMain {
    public static void main(String[] a) throws Exception {
        File dir = new File(a[1]);
        JSONObject meta = new JSONObject(new String(Files.readAllBytes(new File(dir, "metadata.json").toPath()), "UTF-8"));
        GpiLiteModel m = GpiLiteModel.load(new File(dir, "model.gpim"), meta.getString("type"), meta);
        StreamTokenizer t = new StreamTokenizer(new BufferedReader(new FileReader(a[0])));
        t.resetSyntax(); t.wordChars('!', '~'); t.whitespaceChars(0, ' ');
        t.nextToken();
        int n = Integer.parseInt(t.sval);
        StringBuilder sb = new StringBuilder();
        for (int c = 0; c < n; c++) {
            t.nextToken(); int w = Integer.parseInt(t.sval);
            t.nextToken(); int h = Integer.parseInt(t.sval);
            int[] px = new int[w * h];
            for (int i = 0; i < px.length; i++) { t.nextToken(); px[i] = Integer.parseInt(t.sval); }
            GpiLiteLocator.Result r = m.locate(px, w, h);
            sb.append("image ").append(c).append(" windows ").append(r.windows).append('\n');
            for (GpiLiteLocator.Region g : r.regions)
                sb.append(String.format(Locale.US, "%s %.9f %d %d %d %d%n", g.label, g.score, g.x, g.y, g.w, g.h));
        }
        System.out.print(sb);
    }
}
