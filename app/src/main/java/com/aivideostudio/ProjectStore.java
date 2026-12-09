package com.aivideostudio;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Local-only project persistence. No network, no cloud. */
public final class ProjectStore {
    public static final String PREFS = "makerr_project_v2";
    private static final String KEY_PROJECT = "project_json";

    public enum Stage {
        IDLE("جاهز"),
        ANALYZING("تحليل الفكرة"),
        SCRIPT_READY("السيناريو جاهز"),
        SCENES_READY("المشاهد جاهزة"),
        ASSET_PLANNING("تخطيط الوسائط"),
        ASSET_REVIEW("مراجعة الوسائط"),
        CANVA_SEARCH("بحث Canva"),
        TEMPLATE_REVIEW("مراجعة القالب"),
        VOICE_GENERATION("التعليق الصوتي"),
        SUBTITLE_GENERATION("الترجمة"),
        CAPCUT_IMPORT("استيراد CapCut"),
        TIMELINE_ASSEMBLY("ترتيب الخط الزمني"),
        EDITING_REVIEW("مراجعة المونتاج"),
        PREVIEW_READY("المعاينة جاهزة"),
        EXPORT_APPROVAL("بانتظار موافقة التصدير"),
        COMPLETED("مكتمل"),
        FAILED("فشل"),
        CANCELLED("أُلغي");

        public final String label;
        Stage(String label) { this.label = label; }
    }

    public static final class Project {
        public String id = UUID.randomUUID().toString();
        public String prompt = "";
        public Stage stage = Stage.IDLE;
        public String statusMessage = "جاهز لإنشاء مشروعك";
        public String geminiResponse = "";
        public String canvaSearch = "";
        public String canvaTemplateStatus = ""; // none/searching/results_ready/selected
        public String canvaTemplateNote = "";
        public String lastError = "";
        public int durationSeconds = 60;
        public String format = "9:16 عمودي";
        public String mood = "سينمائي";
        public String language = "العربية";
        public final List<SceneItem> scenes = new ArrayList<>();
        public final List<String> mediaUris = new ArrayList<>();
        public long updatedAt = System.currentTimeMillis();
    }

    public static final class SceneItem {
        public int number;
        public int startSeconds;
        public int endSeconds;
        public String title = "";
        public String visual = "";
        public String text = "";
        public String audio = "";
        public String imagePrompt = "";
        public String assetUri = "";
        public String assetStatus = "pending"; // pending/ready/missing
    }

    private ProjectStore() {}

    public static Project load(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String raw = sp.getString(KEY_PROJECT, "");
        if (raw == null || raw.trim().isEmpty()) return new Project();
        try {
            JSONObject o = new JSONObject(raw);
            Project p = new Project();
            p.id = o.optString("id", p.id);
            p.prompt = o.optString("prompt", "");
            p.stage = safeStage(o.optString("stage", "IDLE"));
            p.statusMessage = o.optString("statusMessage", "");
            p.geminiResponse = o.optString("geminiResponse", "");
            p.canvaSearch = o.optString("canvaSearch", "");
            p.canvaTemplateStatus = o.optString("canvaTemplateStatus", "");
            p.canvaTemplateNote = o.optString("canvaTemplateNote", "");
            p.lastError = o.optString("lastError", "");
            p.durationSeconds = o.optInt("durationSeconds", 60);
            p.format = o.optString("format", "9:16 عمودي");
            p.mood = o.optString("mood", "سينمائي");
            p.language = o.optString("language", "العربية");
            p.updatedAt = o.optLong("updatedAt", System.currentTimeMillis());
            JSONArray scenes = o.optJSONArray("scenes");
            if (scenes != null) {
                for (int i = 0; i < scenes.length(); i++) {
                    JSONObject s = scenes.optJSONObject(i);
                    if (s == null) continue;
                    SceneItem it = new SceneItem();
                    it.number = s.optInt("number", i + 1);
                    it.startSeconds = s.optInt("startSeconds", 0);
                    it.endSeconds = s.optInt("endSeconds", 0);
                    it.title = s.optString("title", "");
                    it.visual = s.optString("visual", "");
                    it.text = s.optString("text", "");
                    it.audio = s.optString("audio", "");
                    it.imagePrompt = s.optString("imagePrompt", "");
                    it.assetUri = s.optString("assetUri", "");
                    it.assetStatus = s.optString("assetStatus", "pending");
                    p.scenes.add(it);
                }
            }
            JSONArray media = o.optJSONArray("mediaUris");
            if (media != null) {
                for (int i = 0; i < media.length(); i++) {
                    String u = media.optString(i, "");
                    if (u != null && !u.trim().isEmpty()) p.mediaUris.add(u);
                }
            }
            return p;
        } catch (Exception ignored) {
            return new Project();
        }
    }

    public static void save(Context ctx, Project p) {
        if (p == null) return;
        p.updatedAt = System.currentTimeMillis();
        try {
            JSONObject o = new JSONObject();
            o.put("id", p.id);
            o.put("prompt", p.prompt);
            o.put("stage", p.stage.name());
            o.put("statusMessage", p.statusMessage);
            o.put("geminiResponse", p.geminiResponse);
            o.put("canvaSearch", p.canvaSearch);
            o.put("canvaTemplateStatus", p.canvaTemplateStatus);
            o.put("canvaTemplateNote", p.canvaTemplateNote);
            o.put("lastError", p.lastError);
            o.put("durationSeconds", p.durationSeconds);
            o.put("format", p.format);
            o.put("mood", p.mood);
            o.put("language", p.language);
            o.put("updatedAt", p.updatedAt);
            JSONArray scenes = new JSONArray();
            for (SceneItem s : p.scenes) {
                JSONObject so = new JSONObject();
                so.put("number", s.number);
                so.put("startSeconds", s.startSeconds);
                so.put("endSeconds", s.endSeconds);
                so.put("title", s.title);
                so.put("visual", s.visual);
                so.put("text", s.text);
                so.put("audio", s.audio);
                so.put("imagePrompt", s.imagePrompt);
                so.put("assetUri", s.assetUri);
                so.put("assetStatus", s.assetStatus);
                scenes.put(so);
            }
            o.put("scenes", scenes);
            JSONArray media = new JSONArray();
            for (String u : p.mediaUris) media.put(u);
            o.put("mediaUris", media);
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_PROJECT, o.toString()).apply();
        } catch (Exception ignored) { }
    }

    public static void clear(Context ctx) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY_PROJECT).apply();
    }

    public static Project fromPlan(PromptPlanner.Plan plan) {
        Project p = new Project();
        if (plan == null) return p;
        p.prompt = plan.originalPrompt;
        p.durationSeconds = plan.durationSeconds;
        p.format = plan.format;
        p.mood = plan.mood;
        p.language = plan.language;
        p.stage = Stage.SCENES_READY;
        p.statusMessage = "تم إنشاء خطة المشاهد";
        for (PromptPlanner.Scene s : plan.scenes) {
            SceneItem it = new SceneItem();
            it.number = s.number;
            it.startSeconds = s.startSeconds;
            it.endSeconds = s.endSeconds;
            it.title = s.title;
            it.visual = s.visual;
            it.text = s.text;
            it.audio = s.audio;
            it.imagePrompt = s.imagePrompt;
            p.scenes.add(it);
        }
        return p;
    }

    public static void applyPlan(Project p, PromptPlanner.Plan plan) {
        if (p == null || plan == null) return;
        p.prompt = plan.originalPrompt;
        p.durationSeconds = plan.durationSeconds;
        p.format = plan.format;
        p.mood = plan.mood;
        p.language = plan.language;
        p.stage = Stage.SCENES_READY;
        p.statusMessage = "تم إنشاء خطة المشاهد";
        p.scenes.clear();
        for (PromptPlanner.Scene s : plan.scenes) {
            SceneItem it = new SceneItem();
            it.number = s.number;
            it.startSeconds = s.startSeconds;
            it.endSeconds = s.endSeconds;
            it.title = s.title;
            it.visual = s.visual;
            it.text = s.text;
            it.audio = s.audio;
            it.imagePrompt = s.imagePrompt;
            p.scenes.add(it);
        }
    }

    public static String exportText(Project p) {
        if (p == null) return "";
        StringBuilder out = new StringBuilder();
        out.append("MAKERR AI — Project\n");
        out.append("ID: ").append(p.id).append("\n");
        out.append("Stage: ").append(p.stage.name()).append("\n");
        out.append("Prompt: ").append(p.prompt).append("\n");
        out.append("Duration: ").append(p.durationSeconds).append("s\n");
        out.append("Format: ").append(p.format).append("\n");
        out.append("Mood: ").append(p.mood).append("\n");
        out.append("Language: ").append(p.language).append("\n");
        out.append("Canva search: ").append(p.canvaSearch).append("\n");
        out.append("Canva template status: ").append(p.canvaTemplateStatus).append("\n");
        out.append("Canva template note: ").append(p.canvaTemplateNote).append("\n\n");
        for (SceneItem s : p.scenes) {
            out.append("Scene ").append(s.number).append(" (")
                    .append(s.startSeconds).append("-").append(s.endSeconds).append("s)\n");
            out.append("Title: ").append(s.title).append("\n");
            out.append("Visual: ").append(s.visual).append("\n");
            out.append("Text: ").append(s.text).append("\n");
            out.append("Audio: ").append(s.audio).append("\n");
            out.append("ImagePrompt: ").append(s.imagePrompt).append("\n");
            out.append("AssetUri: ").append(s.assetUri).append("\n");
            out.append("AssetStatus: ").append(s.assetStatus).append("\n\n");
        }
        if (p.geminiResponse != null && !p.geminiResponse.trim().isEmpty()) {
            out.append("Gemini Response:\n").append(p.geminiResponse).append("\n");
        }
        return out.toString();
    }

    private static Stage safeStage(String name) {
        try { return Stage.valueOf(name); } catch (Exception e) { return Stage.IDLE; }
    }
}
