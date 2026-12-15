package za.briefing.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.RemoteViews;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Home-screen widget. Reads the same data.json as the app, caches it, and adapts to its size:
 *  - small (narrow & short): fuel + repo
 *  - wide & short: the two top stories
 *  - taller: fuel + top stories
 *  - very tall (about 5 rows or more on a 5x6 grid): also the next stories in each list
 */
public class BriefingWidget extends AppWidgetProvider {

    static final String DATA_URL = "https://pjfurious.github.io/daily-briefing/data.json";
    static final String ACTION_REFRESH = "za.briefing.app.WIDGET_REFRESH";
    static final String ACTION_REDRAW = "za.briefing.app.WIDGET_REDRAW";
    static final String PREFS = "briefing_widget";

    @Override
    public void onUpdate(Context ctx, AppWidgetManager mgr, int[] ids) {
        drawAll(ctx);           // show cached data straight away
        fetchAsync(ctx);        // then refresh in the background
    }

    @Override
    public void onAppWidgetOptionsChanged(Context ctx, AppWidgetManager mgr, int id, Bundle opts) {
        draw(ctx, mgr, id);     // resized: re-layout from cache
    }

    @Override
    public void onReceive(Context ctx, Intent intent) {
        super.onReceive(ctx, intent);
        String a = intent.getAction();
        if (ACTION_REFRESH.equals(a)) {
            prefs(ctx).edit().putBoolean("loading", true).apply();
            drawAll(ctx);
            fetchAsync(ctx);
        } else if (ACTION_REDRAW.equals(a)) {
            drawAll(ctx);
        }
    }

    /** Called by the app whenever unread counts / tokens / region change. */
    static void redraw(Context ctx) {
        Intent i = new Intent(ctx, BriefingWidget.class);
        i.setAction(ACTION_REDRAW);
        ctx.sendBroadcast(i);
    }

    /** Store a fresh copy of data.json (from the widget's own download or from the app). */
    static boolean saveData(Context ctx, String body) {
        try {
            new JSONObject(body); // only cache valid JSON
            prefs(ctx).edit().putString("data", body).remove("err")
                .putLong("fetchedAt", System.currentTimeMillis()).apply();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private void fetchAsync(final Context ctx) {
        final PendingResult pr = goAsync();
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    HttpURLConnection c = (HttpURLConnection) new URL(DATA_URL + "?t=" + System.currentTimeMillis()).openConnection();
                    c.setConnectTimeout(10000);
                    c.setReadTimeout(15000);
                    c.setUseCaches(false);
                    c.setRequestProperty("User-Agent", "BriefingWidget/5 (Android)");
                    int code = c.getResponseCode();
                    if (code != 200) prefs(ctx).edit().putString("err", "Server said " + code).apply();
                    if (code == 200) {
                        InputStream in = c.getInputStream();
                        ByteArrayOutputStream out = new ByteArrayOutputStream();
                        byte[] buf = new byte[8192];
                        int n;
                        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                        in.close();
                        String body = out.toString("UTF-8");
                        saveData(ctx, body);
                    }
                    c.disconnect();
                } catch (Exception e) {
                    // offline or bad response: keep the last good copy, remember why
                    String m = e.getMessage();
                    prefs(ctx).edit().putString("err", e.getClass().getSimpleName() + (m == null ? "" : ": " + m)).apply();
                } finally {
                    prefs(ctx).edit().putBoolean("loading", false).apply();
                    drawAll(ctx);
                    pr.finish();
                }
            }
        }).start();
    }

    static void drawAll(Context ctx) {
        AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
        int[] ids = mgr.getAppWidgetIds(new ComponentName(ctx, BriefingWidget.class));
        for (int id : ids) draw(ctx, mgr, id);
    }

    private static PendingIntent openApp(Context ctx, String what, int code) {
        Intent i = new Intent(ctx, MainActivity.class);
        i.setAction(Intent.ACTION_VIEW);
        i.setData(Uri.parse("briefing://open/" + what)); // unique per target
        i.putExtra("open", what);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(ctx, code, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static void draw(Context ctx, AppWidgetManager mgr, int id) {
        RemoteViews v = new RemoteViews(ctx.getPackageName(), R.layout.widget);
        SharedPreferences p = prefs(ctx);

        // ----- size -> what to show (dp) -----
        Bundle o = mgr.getAppWidgetOptions(id);
        int w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250);
        int h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 180);
        boolean narrow = w < 200;
        boolean shortH = h < 175;
        boolean showFuel = !( !narrow && shortH );   // wide & short -> stories only
        boolean showStories = !( narrow && shortH ); // small square -> fuel only
        // how many extra headlines fit under each top story, based on the widget's height
        boolean fuelMore = showFuel && h >= 420;              // tall: all fuels, prime and every projection
        if (!showStories && h >= 300) fuelMore = true;        // narrow & tall: fuel only, so show it all
        int storyArea = showFuel ? h - 250 - (fuelMore ? 130 : 0) : h - 70;
        int perBox = showStories ? storyArea / 2 : 0;
        int extra = Math.max(0, Math.min(8, (perBox - 70) / 22));
        boolean showMore = extra > 0;
        v.setViewVisibility(R.id.w_fuel, showFuel ? View.VISIBLE : View.GONE);
        v.setViewVisibility(R.id.w_stories, showStories ? View.VISIBLE : View.GONE);
        v.setViewVisibility(R.id.w_rowB, fuelMore ? View.VISIBLE : View.GONE);
        v.setViewVisibility(R.id.w_rowC, fuelMore ? View.VISIBLE : View.GONE);
        v.setViewVisibility(R.id.w_ai_more, showMore ? View.VISIBLE : View.GONE);
        v.setViewVisibility(R.id.w_cr_more, showMore ? View.VISIBLE : View.GONE);

        // ----- taps -----
        v.setOnClickPendingIntent(R.id.w_header, openApp(ctx, "app", 1));
        v.setOnClickPendingIntent(R.id.w_fuel, openApp(ctx, "rates", 2));
        v.setOnClickPendingIntent(R.id.w_ai_row, openApp(ctx, "ai-top", 3));
        v.setOnClickPendingIntent(R.id.w_cr_row, openApp(ctx, "crypto-top", 4));
        Intent r = new Intent(ctx, BriefingWidget.class);
        r.setAction(ACTION_REFRESH);
        v.setOnClickPendingIntent(R.id.w_refresh, PendingIntent.getBroadcast(ctx, 5, r,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));

        // ----- content -----
        String raw = p.getString("data", null);
        boolean loading = p.getBoolean("loading", false);
        if (raw == null) {
            String err = p.getString("err", null);
            v.setTextViewText(R.id.w_updated, loading ? "Updating…"
                : err != null ? "Couldn't load (" + err + "). Open the app once." : "Open the app once to load");
            mgr.updateAppWidget(id, v);
            return;
        }
        try {
            JSONObject d = new JSONObject(raw);
            String region = p.getString("region", "inland");
            JSONObject state = new JSONObject(p.getString("state", "{}"));

            // header
            String upd = "Updated " + shortDate(d.optString("updated", ""));
            if (loading) upd = "Updating…";
            else if (isStale(d.optString("updatedIso", ""))) upd += " · old";
            else if (p.getString("err", null) != null
                && System.currentTimeMillis() - p.getLong("fetchedAt", 0) > 2L * 3600 * 1000) upd += " · offline";
            v.setTextViewText(R.id.w_updated, upd);

            // fuel + rates tiles
            JSONObject fuel = d.optJSONObject("fuel");
            JSONArray rows = fuel == null ? null : fuel.optJSONArray(region);
            String vs = fuel == null ? "" : fuel.optString("vs", "");
            v.setTextViewText(R.id.w_fuel_head, "FUEL & RATES · " + ("coastal".equals(region) ? "COASTAL" : "INLAND")
                + (fuel != null && !fuel.optString("effective").isEmpty() ? " · FROM " + fuel.optString("effective").toUpperCase(Locale.US) : ""));
            fuelTile(ctx, v, find(rows, "Petrol 95"), R.id.t95_v, R.id.t95_c, vs);
            fuelTile(ctx, v, find(rows, "Petrol 93"), R.id.t93_v, R.id.t93_c, vs);
            fuelTile(ctx, v, find(rows, "Diesel 500ppm"), R.id.td500_v, R.id.td500_c, vs);
            fuelTile(ctx, v, find(rows, "Diesel 50ppm"), R.id.td50_v, R.id.td50_c, vs);
            JSONObject rates = d.optJSONObject("rates");
            if (rates != null) {
                v.setTextViewText(R.id.trepo_v, rates.optString("repo", "—"));
                v.setTextViewText(R.id.trepo_c, rates.optString("lastSet", ""));
                v.setTextColor(R.id.trepo_c, ctx.getResources().getColor(R.color.w_muted, null));
                v.setTextViewText(R.id.tprime_v, rates.optString("prime", "—"));
                v.setTextViewText(R.id.tprime_c, "");
            }
            String fn = fuelNext(d, fuelMore), sn = sarbNext(d);
            v.setTextViewText(R.id.w_next, fn);
            v.setTextViewText(R.id.w_next2, sn);
            v.setViewVisibility(R.id.w_next, fn.length() == 0 ? View.GONE : View.VISIBLE);
            v.setViewVisibility(R.id.w_next2, sn.length() == 0 ? View.GONE : View.VISIBLE);
            v.setViewVisibility(R.id.w_div, fn.length() + sn.length() == 0 ? View.GONE : View.VISIBLE);

            // stories
            JSONArray tokens = state.optJSONArray("tokens");
            int aiUnread = state.optInt("ai", -1), crUnread = state.optInt("crypto", -1);
            JSONArray ai = d.optJSONArray("ai");
            JSONArray cr = filterCrypto(d.optJSONArray("crypto"), tokens);
            JSONObject aiTop = top(ai), crTop = top(cr);
            v.setTextViewText(R.id.w_ai_label, "★ AI TOP STORY" + unread(aiUnread));
            v.setTextViewText(R.id.w_ai_title, aiTop == null ? "No AI news today" : aiTop.optString("title"));
            v.setTextViewText(R.id.w_cr_label, "★ CRYPTO TOP STORY" + unread(crUnread));
            v.setTextViewText(R.id.w_cr_title, crTop == null ? "No news for your tokens" : crTop.optString("title"));
            if (showMore) {
                v.setTextViewText(R.id.w_ai_more, others(ai, aiTop, extra));
                v.setTextViewText(R.id.w_cr_more, others(cr, crTop, extra));
            }
        } catch (Exception e) {
            v.setTextViewText(R.id.w_updated, "Couldn't read update · tap ↻");
        }
        mgr.updateAppWidget(id, v);
    }

    // ---------- helpers ----------
    private static String unread(int n) {
        return n > 0 ? "  ·  " + n + " UNREAD" : "";
    }

    private static JSONObject find(JSONArray rows, String key) {
        if (rows == null) return null;
        for (int i = 0; i < rows.length(); i++) {
            JSONObject r = rows.optJSONObject(i);
            if (r != null && key.equalsIgnoreCase(r.optString("k"))) return r;
        }
        return null;
    }

    private static JSONObject top(JSONArray list) {
        if (list == null || list.length() == 0) return null;
        for (int i = 0; i < list.length(); i++) {
            JSONObject it = list.optJSONObject(i);
            if (it != null && it.optBoolean("top")) return it;
        }
        return list.optJSONObject(0);
    }

    /** keep only crypto items for the user's chosen tokens (or market-wide ones) */
    private static JSONArray filterCrypto(JSONArray list, JSONArray tokens) {
        if (list == null || tokens == null || tokens.length() == 0) return list;
        JSONArray out = new JSONArray();
        for (int i = 0; i < list.length(); i++) {
            JSONObject it = list.optJSONObject(i);
            JSONArray tags = it == null ? null : it.optJSONArray("tags");
            if (tags == null) continue;
            boolean keep = false;
            for (int t = 0; t < tags.length() && !keep; t++) {
                String tag = tags.optString(t);
                if ("ALL".equals(tag)) keep = true;
                for (int k = 0; k < tokens.length() && !keep; k++) if (tag.equals(tokens.optString(k))) keep = true;
            }
            if (keep) out.put(it);
        }
        return out;
    }

    private static String others(JSONArray list, JSONObject skip, int max) {
        if (list == null) return "";
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (int i = 0; i < list.length() && n < max; i++) {
            JSONObject it = list.optJSONObject(i);
            if (it == null || it == skip) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append("• ").append(it.optString("title"));
            n++;
        }
        return sb.toString();
    }

    private static void line(StringBuilder L, StringBuilder V, String label, String value) {
        if (L.length() > 0) { L.append('\n'); V.append('\n'); }
        L.append(label);
        V.append(value);
    }

    private static boolean upcomingStillValid(JSONObject d) {
        JSONObject meta = d.optJSONObject("upcomingMeta");
        if (meta == null) return true;
        Date when = parseIso(meta.optString("iso", ""));
        return when == null || when.after(new Date());
    }

    private static void fuelTile(Context ctx, RemoteViews v, JSONObject r, int valueId, int changeId, String vs) {
        if (r == null) { v.setTextViewText(valueId, "—"); v.setTextViewText(changeId, ""); return; }
        v.setTextViewText(valueId, "R" + r.optString("v"));
        String dd = r.optString("d", "");
        v.setTextViewText(changeId, dd.isEmpty() ? "" : dd + (vs.isEmpty() ? "" : " vs " + vs));
        v.setTextColor(changeId, ctx.getResources().getColor(
            "up".equals(r.optString("dir")) ? R.color.w_bad : R.color.w_good, null));
    }

    /** "Next: Petrol 95 ≈ −R1.79 · Diesel ≈ −R1.23 to −R1.61 (6 Jan)" */
    private static String fuelNext(JSONObject d, boolean all) {
        JSONArray up = d.optJSONArray("upcoming");
        if (up == null || up.length() == 0 || !upcomingStillValid(d)) return "";
        StringBuilder sb = new StringBuilder("⛽ Next: ");
        String when = "";
        int n = 0;
        for (int i = 0; i < up.length(); i++) {
            JSONObject u = up.optJSONObject(i);
            if (u == null) continue;
            String what = u.optString("what");
            if (!all && what.contains("93")) continue;          // keep the compact line short
            if (n++ > 0) sb.append(" · ");
            sb.append(what.replace(" (wholesale)", "")).append(' ').append(u.optString("chg"));
            if (when.isEmpty()) when = u.optString("sub").replace("From ", "");
        }
        if (!when.isEmpty()) sb.append(" (").append(when.replaceAll(" 20\\d\\d$", "")).append(")");
        return sb.toString();
    }

    /** "🏦 SARB 28 Jan · 45 days · +0.25% expected" */
    private static String sarbNext(JSONObject d) {
        JSONObject rates = d.optJSONObject("rates");
        JSONObject next = rates == null ? null : rates.optJSONObject("next");
        Date when = next == null ? null : parseIso(next.optString("iso", ""));
        if (when == null) return "";
        long days = (long) Math.ceil((when.getTime() - System.currentTimeMillis()) / 86400000.0);
        if (days < 0) return "";
        StringBuilder sb = new StringBuilder("🏦 SARB ");
        sb.append(new SimpleDateFormat("d MMM", Locale.US).format(when)).append(" · ")
          .append(days == 0 ? "today" : days == 1 ? "tomorrow" : days + " days");
        JSONObject exp = rates.optJSONObject("expected");
        if (exp != null && !exp.optString("chg").isEmpty()) sb.append(" · ").append(exp.optString("chg")).append(" expected");
        return sb.toString();
    }

    private static Date parseIso(String s) {
        if (s == null || s.length() < 19) return null;
        try {
            // 2027-01-28T15:00:00+02:00 -> drop the colon in the offset for SimpleDateFormat
            String t = s.length() >= 25 ? s.substring(0, 22) + s.substring(23) : s;
            return new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", Locale.US).parse(t);
        } catch (Exception e) {
            return null;
        }
    }

    private static boolean isStale(String iso) {
        Date d = parseIso(iso);
        return d != null && System.currentTimeMillis() - d.getTime() > 36L * 3600 * 1000;
    }

    private static String shortDate(String updated) {
        // "15 December 2026" -> "15 Dec"
        String[] p = updated.split(" ");
        if (p.length >= 2 && p[1].length() >= 3) return p[0] + " " + p[1].substring(0, 3);
        return updated;
    }
}
