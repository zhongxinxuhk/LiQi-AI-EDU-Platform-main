package cn.sec.hn.lqedu.lab;

public record LabImageUpsertRequest(
        String name,
        String tag,
        String framework,
        String dockerRef,
        String description
) {
}