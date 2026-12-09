package com.aivideostudio;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Lightweight, fully offline prompt-to-shot planner. It does not generate media. */
public final class PromptPlanner {
    public static final class Scene {
        public final int number;
        public final int startSeconds;
        public final int endSeconds;
        public final String title;
        public final String visual;
        public final String text;
        public final String audio;
        public final String imagePrompt;

        Scene(int number, int start, int end, String title, String visual, String text, String audio, String imagePrompt) {
            this.number = number;
            this.startSeconds = start;
            this.endSeconds = end;
            this.title = title;
            this.visual = visual;
            this.text = text;
            this.audio = audio;
            this.imagePrompt = imagePrompt;
        }
    }

    public static final class Plan {
        public final String originalPrompt;
        public final int durationSeconds;
        public final String format;
        public final String mood;
        public final String language;
        public final List<Scene> scenes;

        Plan(String prompt, int duration, String format, String mood, String language, List<Scene> scenes) {
            this.originalPrompt = prompt;
            this.durationSeconds = duration;
            this.format = format;
            this.mood = mood;
            this.language = language;
            this.scenes = scenes;
        }

        public String toReadableText() {
            StringBuilder out = new StringBuilder();
            out.append("خطة المونتاج — MAKERR AI\n");
            out.append("المدة: ").append(durationSeconds).append(" ثانية | المقاس: ").append(format).append("\n");
            out.append("الأسلوب: ").append(mood).append(" | اللغة: ").append(language).append("\n\n");
            for (Scene s : scenes) {
                out.append("المشهد ").append(s.number).append(" (").append(s.startSeconds)
                   .append("–").append(s.endSeconds).append(" ثانية)\n");
                out.append("الصورة: ").append(s.visual).append("\n");
                out.append("النص: ").append(s.text).append("\n");
                out.append("الصوت: ").append(s.audio).append("\n");
                out.append("وصف توليد الصورة: ").append(s.imagePrompt).append("\n\n");
            }
            out.append("الوصف الأصلي: ").append(originalPrompt);
            return out.toString();
        }
    }

    private PromptPlanner() {}

    public static Plan parseGeminiPlan(String response, String fallbackPrompt) {
        String raw = response == null ? "" : response.trim();
        if (raw.isEmpty()) return create(fallbackPrompt);

        String search = extractCanvaSearch(raw);
        // remove marker line
        String cleaned = raw.replaceAll("(?im)^\\s*MAKERR_RESULT_ID:.*$", "").trim();
        // extract basic metadata hints
        int duration = extractDuration(cleaned + "\n" + fallbackPrompt);
        String format = containsAny(cleaned + " " + fallbackPrompt, "16:9", "أفقي", "youtube", "يوتيوب") ? "16:9 أفقي"
                : containsAny(cleaned + " " + fallbackPrompt, "1:1", "مربع", "square") ? "1:1 مربع" : "9:16 عمودي";
        String mood = containsAny(cleaned, "رعب", "غامض", "mystery", "horror") ? "غامض / تشويقي"
                : containsAny(cleaned, "حزين", "sad", "درامي") ? "درامي"
                : containsAny(cleaned, "حماسي", "رياضة", "action", "حركة") ? "حماسي"
                : containsAny(cleaned, "وثائقي", "documentary") ? "وثائقي" : "سينمائي";
        String language = containsAny(cleaned, "english", "إنجليزي") ? "الإنجليزية" : "العربية";

        List<Scene> scenes = new ArrayList<>();
        // Try to parse blocks starting with "مشهد" or "Scene"
        String[] lines = cleaned.split("\\r?\\n");
        StringBuilder current = new StringBuilder();
        for (String line : lines) {
            String t = line.trim();
            if (t.isEmpty()) continue;
            if (t.toUpperCase().startsWith("CANVA_SEARCH:")) continue;
            boolean isSceneHeader = t.matches("(?i)^(?:[-*]\\s*)?(?:المشهد|مشهد|scene)\\s*\\d+.*") ;
            if (isSceneHeader && current.length() > 0) {
                Scene sc = parseSceneBlock(current.toString(), scenes.size() + 1, duration);
                if (sc != null) scenes.add(sc);
                current.setLength(0);
            }
            current.append(t).append("\n");
        }
        if (current.length() > 0) {
            Scene sc = parseSceneBlock(current.toString(), scenes.size() + 1, duration);
            if (sc != null) scenes.add(sc);
        }

        // fallback: split by numbered bullets
        if (scenes.isEmpty()) {
            current.setLength(0);
            for (String line : lines) {
                String t = line.trim();
                if (t.matches("^(?:\\d+[\\).\\-]|[-*])\\s+.*") && current.length() > 0) {
                    Scene sc = parseSceneBlock(current.toString(), scenes.size() + 1, duration);
                    if (sc != null) scenes.add(sc);
                    current.setLength(0);
                }
                if (!t.isEmpty() && !t.toUpperCase().startsWith("CANVA_SEARCH:")) current.append(t).append("\n");
            }
            if (current.length() > 0) {
                Scene sc = parseSceneBlock(current.toString(), scenes.size() + 1, duration);
                if (sc != null) scenes.add(sc);
            }
        }

        if (scenes.isEmpty()) {
            // last fallback to local planner
            Plan local = create((fallbackPrompt == null || fallbackPrompt.trim().isEmpty()) ? cleaned : fallbackPrompt);
            // but keep canva search hint in prompt text by returning local
            return new Plan(fallbackPrompt == null ? cleaned : fallbackPrompt, local.durationSeconds, local.format, local.mood, local.language, local.scenes);
        }

        // normalize timing across parsed scenes
        int count = Math.max(1, scenes.size());
        List<Scene> normalized = new ArrayList<>();
        for (int i = 0; i < scenes.size(); i++) {
            Scene s = scenes.get(i);
            int start = (int) Math.round((double) duration * i / count);
            int end = (int) Math.round((double) duration * (i + 1) / count);
            normalized.add(new Scene(i + 1, start, end, s.title, s.visual, s.text, s.audio, s.imagePrompt));
        }
        return new Plan((fallbackPrompt == null || fallbackPrompt.trim().isEmpty()) ? cleaned : fallbackPrompt, duration, format, mood, language, normalized);
    }

    private static Scene parseSceneBlock(String block, int number, int totalDuration) {
        String b = block == null ? "" : block.trim();
        if (b.isEmpty()) return null;
        String lower = b.toLowerCase(Locale.ROOT);
        // skip preamble blocks that are not scenes
        boolean hasSceneKeyword = lower.contains("مشهد") || lower.contains("scene")
                || lower.contains("وصف") || lower.contains("نص") || lower.contains("تعليق") || lower.contains("صوت") || b.length() < 500;
        if (!hasSceneKeyword && number == 1 && b.length() > 300) {
            // maybe intro paragraph; ignore if no scene markers
            if (!b.matches("(?s).*(?:مشهد|Scene)\\s*\\d+.*")) return null;
        }
        String title = "مشهد " + number;
        java.util.regex.Matcher mh = java.util.regex.Pattern.compile("(?i)(?:المشهد|مشهد|scene)\\s*(\\d+)[:\\-\\s]*(.*)").matcher(b.split("\\n")[0].trim());
        if (mh.find()) {
            try { number = Integer.parseInt(mh.group(1)); } catch (Exception ignored) {}
            String rest = mh.group(2) == null ? "" : mh.group(2).trim();
            if (!rest.isEmpty()) title = rest;
        }

        String visual = extractField(b, new String[]{"وصف بصري", "الوصف البصري", "الصورة", "لقطة", "Visual", "Scene"});
        String text = extractField(b, new String[]{"نص الشاشة", "النص", "Text", "On-screen", "Overlay"});
        String audio = extractField(b, new String[]{"التعليق الصوتي", "تعليق صوتي", "الصوت", "Voiceover", "Audio", "SFX", "المؤثر"});
        if (visual.isEmpty()) visual = firstMeaningfulLine(b);
        if (text.isEmpty()) text = title;
        if (audio.isEmpty()) audio = "تعليق صوتي واضح مع موسيقى مناسبة منخفضة.";
        String imagePrompt = "مشهد سينمائي واقعي: " + visual + ". بدون نص داخل الصورة، إضاءة واضحة، مناسب للفيديو العمودي/الأفقي حسب المشروع.";
        return new Scene(number, 0, 0, title, visual, text, audio, imagePrompt);
    }

    private static String extractField(String block, String[] keys) {
        String[] lines = block.split("\\r?\\n");
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            for (String key : keys) {
                String k = key.toLowerCase(Locale.ROOT);
                String l = line.toLowerCase(Locale.ROOT);
                int idx = l.indexOf(k);
                if (idx >= 0) {
                    String val = line.substring(idx + key.length()).replaceFirst("^[\\s:：\\-]+", "").trim();
                    if (val.isEmpty() && i + 1 < lines.length) val = lines[i + 1].trim();
                    return cleanValue(val);
                }
            }
        }
        return "";
    }

    private static String firstMeaningfulLine(String block) {
        for (String line : block.split("\\r?\\n")) {
            String t = cleanValue(line);
            if (t.isEmpty()) continue;
            if (t.toUpperCase().startsWith("CANVA_SEARCH:")) continue;
            if (t.matches("(?i)^(?:المشهد|مشهد|scene)\\s*\\d+.*")) continue;
            return t;
        }
        return block.length() > 140 ? block.substring(0, 140).trim() : block.trim();
    }

    private static String cleanValue(String v) {
        if (v == null) return "";
        String t = v.trim();
        t = t.replaceFirst("^[\\-\\*\\d\\.)\\s]+", "").trim();
        t = t.replaceAll("\\s+", " ").trim();
        if (t.length() > 280) t = t.substring(0, 277).trim() + "...";
        return t;
    }

    public static String extractCanvaSearch(String response) {
        if (response == null) return "";
        for (String line : response.split("\\r?\\n")) {
            String trimmed = line.trim();
            int marker = trimmed.toUpperCase().indexOf("CANVA_SEARCH:");
            if (marker >= 0) {
                return trimmed.substring(marker + "CANVA_SEARCH:".length()).trim();
            }
        }
        return "";
    }

    public static Plan create(String prompt) {
        String p = prompt == null ? "" : prompt.trim();
        if (p.isEmpty()) throw new IllegalArgumentException("اكتب وصف الفيديو أولاً.");

        int duration = extractDuration(p);
        String format = containsAny(p, "يوتيوب", "youtube", "أفقي", "landscape") ? "16:9 أفقي"
                : containsAny(p, "مربع", "square") ? "1:1 مربع" : "9:16 عمودي";
        String mood = containsAny(p, "رعب", "غامض", "mystery", "horror") ? "غامض / تشويقي"
                : containsAny(p, "حزين", "sad", "درامي") ? "درامي"
                : containsAny(p, "حماسي", "رياضة", "action", "حركة") ? "حماسي"
                : containsAny(p, "وثائقي", "documentary") ? "وثائقي" : "سينمائي";
        String language = containsAny(p, "إنجليزي", "english") ? "الإنجليزية" : "العربية";

        int count = Math.max(4, Math.min(8, (int)Math.ceil(duration / 10.0)));
        String[] titles = {"افتتاحية جذابة", "تقديم الفكرة", "بداية الحدث", "التفاصيل المهمة",
                "الذروة", "النتيجة", "الخلاصة", "دعوة للتفاعل"};
        String[] visuals = {
                "لقطة افتتاحية قوية من أفضل صورة أو فيديو متاح، مع حركة تقريب بطيئة.",
                "لقطة واسعة توضح المكان أو موضوع الفيديو.",
                "لقطات متتابعة قصيرة تعرض بداية القصة أو الفكرة.",
                "لقطات قريبة وتفاصيل داعمة مع انتقالات هادئة.",
                "أقوى لقطة بصرية، مع إيقاع أسرع وتركيز على الحدث.",
                "لقطة توضح النتيجة أو التحول الذي حدث.",
                "لقطة ختامية هادئة تلخص الفكرة بصرياً.",
                "لقطة أخيرة تترك مساحة لطلب المتابعة أو التفاعل."
        };
        String[] captions = {"عنوان قصير يجذب الانتباه", "ما موضوع الفيديو؟", "كيف بدأت القصة؟",
                "تفصيل يضيف قيمة للمشاهد", "أهم لحظة في الفيديو", "ماذا حدث في النهاية؟",
                "الخلاصة في جملة واحدة", "تابع للمزيد"};
        List<Scene> scenes = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            int start = (int)Math.round((double)duration * i / count);
            int end = (int)Math.round((double)duration * (i + 1) / count);
            String subject = p.length() > 140 ? p.substring(0, 140) : p;
            String imagePrompt = "مشهد سينمائي واقعي للفكرة التالية: " + subject
                    + ". " + visuals[i] + " التكوين " + format
                    + "، إضاءة سينمائية، تفاصيل واضحة، دون كتابة أو شعارات داخل الصورة.";
            scenes.add(new Scene(i + 1, start, end, titles[i], visuals[i], captions[i],
                    i == 0 ? "موسيقى افتتاحية مناسبة، وخفضها تحت التعليق الصوتي."
                            : "استمرار الموسيقى مع مؤثر صوتي خفيف عند الانتقال.", imagePrompt));
        }
        return new Plan(p, duration, format, mood, language, scenes);
    }


    public static String toSrt(Plan plan) {
        StringBuilder out = new StringBuilder();
        int index = 1;
        for (Scene scene : plan.scenes) {
            out.append(index++).append("\n");
            out.append(srtTime(scene.startSeconds)).append(" --> ")
                    .append(srtTime(scene.endSeconds)).append("\n");
            out.append(scene.text).append("\n\n");
        }
        return out.toString();
    }

    public static String toImagePromptPack(Plan plan) {
        StringBuilder out = new StringBuilder("MAKERR AI — أوصاف توليد صور المشاهد\n\n");
        for (Scene scene : plan.scenes) {
            out.append("المشهد ").append(scene.number).append(" — ")
                    .append(scene.startSeconds).append(" إلى ").append(scene.endSeconds)
                    .append(" ثانية\n").append(scene.imagePrompt).append("\n\n");
        }
        return out.toString();
    }

    private static String srtTime(int seconds) {
        int hours = seconds / 3600;
        int minutes = (seconds % 3600) / 60;
        int secs = seconds % 60;
        return String.format(Locale.US, "%02d:%02d:%02d,000", hours, minutes, secs);
    }

    private static int extractDuration(String p) {
        Matcher m = Pattern.compile("(\\d{1,3})\\s*(ثانية|ثواني|second|seconds|sec|دقيقة|دقائق|minute|min)", Pattern.CASE_INSENSITIVE).matcher(p);
        if (m.find()) {
            int n = Integer.parseInt(m.group(1));
            String unit = m.group(2).toLowerCase(Locale.ROOT);
            if (unit.startsWith("دقيق") || unit.startsWith("minute") || unit.equals("min")) n *= 60;
            return Math.max(15, Math.min(600, n));
        }
        return 60;
    }

    private static boolean containsAny(String text, String... words) {
        String lower = text.toLowerCase(Locale.ROOT);
        for (String word : words) if (lower.contains(word.toLowerCase(Locale.ROOT))) return true;
        return false;
    }
}
