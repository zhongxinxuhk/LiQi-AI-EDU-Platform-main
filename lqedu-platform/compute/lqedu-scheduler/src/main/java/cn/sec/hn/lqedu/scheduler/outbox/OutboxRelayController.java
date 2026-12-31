package cn.sec.hn.lqedu.scheduler.outbox;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/scheduler/outbox")
public class OutboxRelayController {

    private final OutboxRelayService relayService;

    public OutboxRelayController(OutboxRelayService relayService) {
        this.relayService = relayService;
    }

    @GetMapping("/stats")
    public Map<String, Object> stats() {
        return relayService.stats();
    }

    @PostMapping("/flush")
    public OutboxRelayService.FlushResult flush() {
        return relayService.flushBatch();
    }
}
