package com.aivideostudio;

import android.content.Context;

/**
 * Central workflow controller inside MAKERR.
 * It decides the next safe action based on local project state and app/service readiness.
 * It does NOT bypass third-party app protections or user approvals.
 */
public final class AIOrchestrator {
    public enum Action {
        CREATE_LOCAL_PLAN,
        LAUNCH_GEMINI,
        WAIT_GEMINI,
        APPLY_GEMINI_PLAN,
        OPEN_CANVA,
        WAIT_CANVA_SELECTION,
        PREPARE_MEDIA,
        OPEN_CAPCUT,
        WAIT_CAPCUT_REVIEW,
        READY_FOR_EXPORT_APPROVAL,
        DONE,
        BLOCKED
    }

    public static final class Decision {
        public final Action action;
        public final String reason;
        public Decision(Action action, String reason) { this.action = action; this.reason = reason; }
    }

    private AIOrchestrator() {}

    public static Decision next(Context ctx, ProjectStore.Project p,
                                boolean geminiEnabled, boolean canvaEnabled, boolean capcutEnabled) {
        if (p == null) return new Decision(Action.BLOCKED, "لا يوجد مشروع.");
        String prompt = p.prompt == null ? "" : p.prompt.trim();
        if (prompt.isEmpty()) return new Decision(Action.BLOCKED, "اكتب فكرة الفيديو أولاً.");

        if (p.scenes == null || p.scenes.isEmpty()) {
            return new Decision(Action.CREATE_LOCAL_PLAN, "لا توجد مشاهد بعد؛ سيتم إنشاء خطة محلية أولاً.");
        }

        // If no Gemini response yet, try Gemini when available, else stay on local plan.
        boolean hasGemini = p.geminiResponse != null && p.geminiResponse.trim().length() > 40;
        if (!hasGemini) {
            if (geminiEnabled) return new Decision(Action.LAUNCH_GEMINI, "الخطة المحلية جاهزة؛ يمكن إرسال الطلب إلى Gemini لتحسينها.");
            return new Decision(Action.PREPARE_MEDIA, "Gemini غير مفعّل؛ سنكمل بالخطة المحلية وتجهيز الوسائط.");
        }

        // Gemini exists but maybe not applied? apply to be safe.
        if (p.stage == ProjectStore.Stage.ANALYZING || p.stage == ProjectStore.Stage.SCRIPT_READY) {
            return new Decision(Action.APPLY_GEMINI_PLAN, "رد Gemini متاح؛ سيتم تحويله إلى مشاهد داخل MAKERR.");
        }

        // Canva stage
        if (p.stage == ProjectStore.Stage.SCENES_READY || p.stage == ProjectStore.Stage.ASSET_PLANNING) {
            if (canvaEnabled) return new Decision(Action.OPEN_CANVA, "المشاهد جاهزة؛ الخطوة التالية فتح Canva بعبارة بحث مقترحة.");
            return new Decision(Action.PREPARE_MEDIA, "Canva غير مفعّل؛ أكمل تجهيز الوسائط يدويًا.");
        }
        if (p.stage == ProjectStore.Stage.CANVA_SEARCH) {
            return new Decision(Action.WAIT_CANVA_SELECTION, "بانتظار مراجعة نتائج Canva واختيار القالب يدويًا.");
        }
        if (p.stage == ProjectStore.Stage.TEMPLATE_REVIEW) {
            boolean hasAssets = hasAnyAsset(p);
            if (!hasAssets) return new Decision(Action.PREPARE_MEDIA, "تم تأكيد القالب؛ اربط الوسائط لكل مشهد قبل CapCut.");
            if (capcutEnabled) return new Decision(Action.OPEN_CAPCUT, "الوسائط جاهزة جزئيًا/كليًا؛ افتح CapCut للاستيراد.");
            return new Decision(Action.BLOCKED, "فعّل خدمة CapCut Accessibility ثم تابع.");
        }
        if (p.stage == ProjectStore.Stage.ASSET_REVIEW) {
            if (capcutEnabled) return new Decision(Action.OPEN_CAPCUT, "الوسائط مرتبطة؛ انتقل إلى CapCut.");
            return new Decision(Action.BLOCKED, "الوسائط جاهزة لكن خدمة CapCut غير مفعّلة.");
        }
        if (p.stage == ProjectStore.Stage.CAPCUT_IMPORT || p.stage == ProjectStore.Stage.TIMELINE_ASSEMBLY || p.stage == ProjectStore.Stage.EDITING_REVIEW) {
            return new Decision(Action.WAIT_CAPCUT_REVIEW, "CapCut قيد التنفيذ اليدوي/المساعد. أكمل الترتيب ثم راجع.");
        }
        if (p.stage == ProjectStore.Stage.PREVIEW_READY) {
            return new Decision(Action.READY_FOR_EXPORT_APPROVAL, "المعاينة جاهزة. التصدير يحتاج موافقة صريحة.");
        }
        if (p.stage == ProjectStore.Stage.COMPLETED) return new Decision(Action.DONE, "المشروع مكتمل.");
        if (p.stage == ProjectStore.Stage.CANCELLED || p.stage == ProjectStore.Stage.FAILED) {
            return new Decision(Action.CREATE_LOCAL_PLAN, "المشروع متوقف؛ يمكن إعادة إنشاء الخطة من الفكرة.");
        }

        return new Decision(Action.PREPARE_MEDIA, "تابع تجهيز الوسائط أو انتقل للخطوة التالية يدويًا.");
    }

    private static boolean hasAnyAsset(ProjectStore.Project p) {
        if (p == null || p.scenes == null) return false;
        for (ProjectStore.SceneItem s : p.scenes) {
            if (s.assetUri != null && !s.assetUri.trim().isEmpty()) return true;
        }
        return false;
    }
}
