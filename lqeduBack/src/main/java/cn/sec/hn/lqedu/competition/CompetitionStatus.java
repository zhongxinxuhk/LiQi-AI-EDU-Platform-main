package cn.sec.hn.lqedu.competition;

/**
 * 竞赛状态机（第 4 期子束 2）。
 *
 * <p>对齐确认单 B4 与页面现有三个筛选标签：报名中 → 进行中 → 已结束。
 */
public enum CompetitionStatus {
    REGISTERING,
    ONGOING,
    ENDED
}
