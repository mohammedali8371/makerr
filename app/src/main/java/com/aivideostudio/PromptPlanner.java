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
