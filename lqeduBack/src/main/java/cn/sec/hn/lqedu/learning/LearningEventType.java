package cn.sec.hn.lqedu.learning;

/**
 * 学习轨迹事件类型。
 *
 * <p>这是<b>事件类型的唯一真源</b>：库里的 {@code event_type} 存枚举名，
 * {@code object_type} 也从这里派生，避免同一个常量在多个类里各写一份字符串。
 * 前端展示用的中文动作名（{@link #label()}）同样放在这里，与 {@code notIntegrated}
 * 的既有约定一致 —— 本仓库的中文展示文案由后端下发，前端不再维护一份对照表。
 *
 * <p><b>新增事件类型的注意事项</b>：{@code object_type} 一旦引入新取值，
 * 必须在 {@code LearningEventRepository#listRecent} 的对象标题解析里补一条 LEFT JOIN，
 * 否则该类型事件的 {@code objectTitle} 会是 null（前端只能显示动作名）。
 */
public enum LearningEventType {

    /** 学生提交作业（含重复提交；每次提交都是一次真实学习行为）。 */
    ASSIGNMENT_SUBMITTED("ASSIGNMENT", "提交作业"),

    /** 教师完成一次作业评分（人工评分与自动评测各记一条）。 */
    ASSIGNMENT_GRADED("ASSIGNMENT", "作业评分");

    private final String objectType;
    private final String label;

    LearningEventType(String objectType, String label) {
        this.objectType = objectType;
        this.label = label;
    }

    /** 事件指向的对象类型，用于解析对象标题。 */
    public String objectType() {
        return objectType;
    }

    /** 中文动作名，前端直接渲染，不做二次映射。 */
    public String label() {
        return label;
    }

    /**
     * 把库里的字符串安全解析成枚举。
     *
     * <p>事件表是「只增不改」的追加日志，且 {@code object_id} 是弱引用，
     * 因此历史上可能存在当前代码已不认识的事件类型。这类记录不该让整个
     * 「学习轨迹」接口 500 —— 返回 null，由调用方按「未知动作」降级展示。
     */
    public static LearningEventType parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return valueOf(raw.trim());
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
