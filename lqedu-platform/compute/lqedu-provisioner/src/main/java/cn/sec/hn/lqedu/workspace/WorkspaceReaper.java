package cn.sec.hn.lqedu.workspace;

import cn.sec.hn.lqedu.provider.ComputeProvider;
import cn.sec.hn.lqedu.provider.InstanceRef;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * TTL 回收：到期先销毁容器，再落 STOPPED；销毁失败保留记录等待下一轮重试。
 */
@Component
public class WorkspaceReaper {

    private static final Logger log = LoggerFactory.getLogger(WorkspaceReaper.class);

    private final WorkspaceRuntimeRepository runtimeRepository;
    private final WorkspaceRepository workspaceRepository;
    private final ComputeProvider computeProvider;

    public WorkspaceReaper(
            WorkspaceRuntimeRepository runtimeRepository,
            WorkspaceRepository workspaceRepository,
            ComputeProvider computeProvider
    ) {
        this.runtimeRepository = runtimeRepository;
        this.workspaceRepository = workspaceRepository;
        this.computeProvider = computeProvider;
    }

    @Scheduled(fixedDelayString = "${lqedu.workspace.reap-interval-ms:30000}")
    public void scheduledReap() {
        reapExpired();
    }

    public int reapExpired() {
        List<WorkspaceRuntime> expired = runtimeRepository.findExpired(50);
        int reclaimed = 0;
        for (WorkspaceRuntime runtime : expired) {
            try {
                computeProvider.destroy(new InstanceRef(
                        runtime.provider(),
                        runtime.instanceId(),
                        runtime.sessionId()
                ));
                runtimeRepository.markStopped(runtime.sessionId());
                workspaceRepository.markStopped(runtime.sessionId());
                reclaimed++;
            } catch (RuntimeException error) {
                runtimeRepository.markFailed(runtime.sessionId(), message(error));
                log.warn("回收工作区失败，session={}：{}", runtime.sessionId(), message(error));
            }
        }
        return reclaimed;
    }

    private static String message(RuntimeException error) {
        return error.getMessage() == null || error.getMessage().isBlank()
                ? error.getClass().getSimpleName()
                : error.getMessage();
    }
}
