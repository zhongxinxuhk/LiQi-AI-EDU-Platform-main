package cn.sec.hn.lqedu.controller;

import cn.sec.hn.lqedu.infrastructure.middleware.MiddlewareHealthResponse;
import cn.sec.hn.lqedu.infrastructure.middleware.MiddlewareHealthService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/system/middleware")
public class MiddlewareHealthController {

    private final MiddlewareHealthService middlewareHealthService;

    public MiddlewareHealthController(MiddlewareHealthService middlewareHealthService) {
        this.middlewareHealthService = middlewareHealthService;
    }

    @GetMapping("/health")
    public ResponseEntity<MiddlewareHealthResponse> health() {
        MiddlewareHealthResponse response = middlewareHealthService.checkAll();
        return ResponseEntity
                .status(response.allUp() ? HttpStatus.OK : HttpStatus.SERVICE_UNAVAILABLE)
                .body(response);
    }
}
