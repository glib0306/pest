package com.gpi.app.logic;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Offline A4 PDF report writer (SRS 10) using Android's built-in PdfDocument. */
public class ReportBuilder {
    private static final float W = 595, H = 842, L = 40, R = 555, TOP = 56, BOTTOM = 800;
    private final PdfDocument doc = new PdfDocument();
    private PdfDocument.Page page;
    private Canvas cv;
    private float y;
    private int pageNo = 0;
    private final String title;
    private final Paint pTitle = new Paint(Paint.ANTI_ALIAS_FLAG), pHead = new Paint(Paint.ANTI_ALIAS_FLAG),
            pBody = new Paint(Paint.ANTI_ALIAS_FLAG), pSmall = new Paint(Paint.ANTI_ALIAS_FLAG), pBold = new Paint(Paint.ANTI_ALIAS_FLAG),
            pFill = new Paint();

    public ReportBuilder(String title, String subtitle) {
        this.title = title;
        pTitle.setTextSize(20); pTitle.setTypeface(Typeface.DEFAULT_BOLD); pTitle.setColor(0xFF1B5E20);
        pHead.setTextSize(13.5f); pHead.setTypeface(Typeface.DEFAULT_BOLD); pHead.setColor(0xFF1B5E20);
        pBody.setTextSize(10); pBody.setColor(0xFF1C2B1E);
        pBold.setTextSize(10); pBold.setTypeface(Typeface.DEFAULT_BOLD); pBold.setColor(0xFF1C2B1E);
        pSmall.setTextSize(8); pSmall.setColor(0xFF5F6F62);
        newPage();
        cv.drawText(title, L, y, pTitle);
        y += 18;
        para(subtitle + "  ·  Generated offline " + new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date()), pSmall);
        y += 6;
    }

    private void newPage() {
        if (page != null) doc.finishPage(page);
        pageNo++;
        page = doc.startPage(new PdfDocument.PageInfo.Builder((int) W, (int) H, pageNo).create());
        cv = page.getCanvas();
        pFill.setColor(0xFF2E7D32);
        cv.drawRect(0, 0, W, 8, pFill);
        cv.drawText("GPI — Green Protection Intelligence · " + title + " · page " + pageNo, L, H - 20, pSmall);
        y = TOP;
    }

    private void need(float h) { if (y + h > BOTTOM) newPage(); }

    public void heading(String s) {
        need(30);
        y += 10;
        cv.drawText(s, L, y, pHead);
        y += 6;
        pFill.setColor(0xFFC8E6C9);
        cv.drawRect(L, y, R, y + 1, pFill);
        y += 12;
    }

    public void para(String s) { para(s, pBody); }

    private void para(String s, Paint p) {
        for (String line : wrap(s == null ? "" : s, p, R - L)) {
            need(14);
            cv.drawText(line, L, y, p);
            y += p.getTextSize() + 4;
        }
    }

    public void kv(String k, String v) {
        List<String> lines = wrap(v == null || v.isEmpty() ? "—" : v, pBody, R - L - 150);
        need(14 * lines.size());
        cv.drawText(k, L, y, pBold);
        for (String line : lines) {
            cv.drawText(line, L + 150, y, pBody);
            y += 14;
        }
    }

    /** Simple table; widths are fractions of the printable width. */
    public void table(String[] head, float[] widths, List<String[]> rows) {
        float tw = R - L;
        need(20);
        pFill.setColor(0xFFE8F5E9);
        cv.drawRect(L, y - 11, R, y + 5, pFill);
        float x = L;
        for (int i = 0; i < head.length; i++) { cv.drawText(clip(head[i], pBold, widths[i] * tw - 4), x + 2, y, pBold); x += widths[i] * tw; }
        y += 16;
        if (rows.isEmpty()) { para("No records."); return; }
        for (String[] r : rows) {
            need(14);
            x = L;
            for (int i = 0; i < head.length && i < r.length; i++) { cv.drawText(clip(r[i] == null ? "" : r[i], pBody, widths[i] * tw - 4), x + 2, y, pBody); x += widths[i] * tw; }
            y += 14;
        }
        y += 4;
    }

    public void space(float h) { y += h; }

    public File save(File f) throws IOException {
        doc.finishPage(page);
        page = null;
        try (FileOutputStream out = new FileOutputStream(f)) { doc.writeTo(out); }
        doc.close();
        return f;
    }

    private static String clip(String s, Paint p, float w) {
        if (p.measureText(s) <= w) return s;
        while (s.length() > 1 && p.measureText(s + "…") > w) s = s.substring(0, s.length() - 1);
        return s + "…";
    }

    private static List<String> wrap(String s, Paint p, float w) {
        List<String> out = new ArrayList<>();
        for (String para : s.split("\n")) {
            StringBuilder line = new StringBuilder();
            for (String word : para.split(" ")) {
                String t = line.length() == 0 ? word : line + " " + word;
                if (p.measureText(t) > w && line.length() > 0) { out.add(line.toString()); line = new StringBuilder(word); }
                else { line = new StringBuilder(t); }
            }
            out.add(line.toString());
        }
        return out;
    }
}
