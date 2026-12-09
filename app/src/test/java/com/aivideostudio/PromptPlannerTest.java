package com.aivideostudio;

import org.junit.Test;
import static org.junit.Assert.*;

public class PromptPlannerTest {

    @Test
    public void createPlan_basic() {
        PromptPlanner.Plan plan = PromptPlanner.create("فيديو قصير عن تاريخ القهوة مدة 60 ثانية عمودي");
        assertNotNull(plan);
        assertTrue(plan.durationSeconds >= 15);
        assertNotNull(plan.scenes);
        assertTrue(plan.scenes.size() >= 4);
        assertEquals("9:16 عمودي", plan.format);
    }

    @Test
    public void parseGeminiPlan_extractsScenesAndSearch() {
        String response = "MAKERR_RESULT_ID:123\n" +
                "CANVA_SEARCH: cinematic coffee history vertical template\n" +
                "مشهد 1: الافتتاح\n" +
                "وصف بصري: كوب قهوة قديم على طاولة خشبية\n" +
                "نص الشاشة: تاريخ القهوة\n" +
                "التعليق الصوتي: بدأت القهوة رحلتها من إثيوبيا\n" +
                "المؤثر الصوتي: موسيقى هادئة\n\n" +
                "مشهد 2: الانتشار\n" +
                "وصف بصري: خريطة قديمة تظهر انتشار القهوة\n" +
                "نص الشاشة: من اليمن إلى العالم\n" +
                "التعليق الصوتي: انتقلت القهوة إلى اليمن ثم إلى العالم\n" +
                "المؤثر الصوتي: انتقال خفيف\n";
        PromptPlanner.Plan plan = PromptPlanner.parseGeminiPlan(response, "تاريخ القهوة");
        assertNotNull(plan);
        assertTrue(plan.scenes.size() >= 2);
        assertEquals("cinematic coffee history vertical template", PromptPlanner.extractCanvaSearch(response));
        assertTrue(plan.scenes.get(0).visual.toLowerCase().contains("قهوة") || plan.scenes.get(0).visual.length() > 0);
    }

    @Test
    public void srt_hasTimings() {
        PromptPlanner.Plan plan = PromptPlanner.create("شرح سريع لمدة 30 ثانية");
        String srt = PromptPlanner.toSrt(plan);
        assertTrue(srt.contains("00:00:00,000"));
        assertTrue(srt.contains("-->"));
    }
}
