package cn.sec.hn.lqedu.console.web;

import cn.sec.hn.lqedu.common.error.ApiException;
import cn.sec.hn.lqedu.console.audit.AuditService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 算力池策略与加速卡型号 κ 算力当量标定（TD §6.2 / UI-11 / UI-12）。
 *
 * <p>当量公式：{@code κi = α·(Ci/C0) + β·(Mi/M0) + γ·(Bi/B0)}，{@code α + β + γ = 1}。</p>
 */
@RestController
@RequestMapping("/api/v1/compute")
public class ComputePoolController {

    public record PoolRequest(String code, String name, String poolType, String infraId,
                              Double reservedRatio, Double borrowThreshold,
                              Integer maxBorrowMinutes, Boolean preemptEnabled,
                              Boolean enabled, String description) {
    }

    public record GpuModelRequest(String modelCode, String name, String vendor,
                                  Double fp16Tflops, Double vramGb, Double bandwidthGbps,
                                  Double alpha, Double beta, Double gamma,
                                  Boolean isBaseline, Boolean enabled) {
    }

    private static final Set<String> POOL_TYPES = Set.of("TEACHING", "RESEARCH", "SHARED");

    private final JdbcTemplate jdbc;
    private final AuditService audit;

    public ComputePoolController(JdbcTemplate jdbc, AuditService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    // ==================== 算力池 (UI-11) ====================

    @GetMapping("/pools")
    public List<Map<String, Object>> listPools() {
        return jdbc.queryForList("""
                SELECT p.*, i.name AS infra_name, i.kind AS infra_kind
                  FROM sys_compute_pool p
                  LEFT JOIN sys_infra i ON i.id = p.infra_id
                 ORDER BY p.pool_type, p.code
                """);
    }

    @PostMapping("/pools")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> createPool(@RequestBody PoolRequest request, HttpServletRequest http) {
        validatePool(request);
        String id = UUID.randomUUID().toString();
        String type = request.poolType().trim().toUpperCase(Locale.ROOT);
        jdbc.update("""
                INSERT INTO sys_compute_pool(id, code, name, pool_type, infra_id, reserved_ratio,
                                             borrow_threshold, max_borrow_minutes, preempt_enabled,
                                             enabled, description, created_at, updated_at, version)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, datetime('now'), datetime('now'), 0)
                """, id, request.code().strip(), request.name().strip(), type, trim(request.infraId()),
                request.reservedRatio() == null ? 0.30 : request.reservedRatio(),
                request.borrowThreshold() == null ? 0.80 : request.borrowThreshold(),
                request.maxBorrowMinutes() == null ? 120 : request.maxBorrowMinutes(),
                Boolean.FALSE.equals(request.preemptEnabled()) ? 0 : 1,
                Boolean.FALSE.equals(request.enabled()) ? 0 : 1,
                trim(request.description()));
        Map<String, Object> created = getPool(id);
        audit.record(http, "COMPUTE_POOL_CREATE", "COMPUTE_POOL", id, null, created);
        return created;
    }

    @PutMapping("/pools/{id}")
    public Map<String, Object> updatePool(@PathVariable String id,
                                          @RequestBody PoolRequest request,
                                          HttpServletRequest http) {
        Map<String, Object> before = getPool(id);
        PoolRequest merged = new PoolRequest(
                request.code() == null ? String.valueOf(before.get("code")) : request.code(),
                request.name() == null ? String.valueOf(before.get("name")) : request.name(),
                request.poolType() == null ? String.valueOf(before.get("pool_type")) : request.poolType(),
                request.infraId() == null ? (String) before.get("infra_id") : request.infraId(),
                request.reservedRatio() == null ? ((Number) before.get("reserved_ratio")).doubleValue() : request.reservedRatio(),
                request.borrowThreshold() == null ? ((Number) before.get("borrow_threshold")).doubleValue() : request.borrowThreshold(),
                request.maxBorrowMinutes() == null ? ((Number) before.get("max_borrow_minutes")).intValue() : request.maxBorrowMinutes(),
                request.preemptEnabled() == null ? ((Number) before.get("preempt_enabled")).intValue() == 1 : request.preemptEnabled(),
                request.enabled() == null ? ((Number) before.get("enabled")).intValue() == 1 : request.enabled(),
                request.description() == null ? (String) before.get("description") : request.description());
        validatePool(merged);
        jdbc.update("""
                UPDATE sys_compute_pool
                   SET code = ?, name = ?, pool_type = ?, infra_id = ?, reserved_ratio = ?,
                       borrow_threshold = ?, max_borrow_minutes = ?, preempt_enabled = ?,
                       enabled = ?, description = ?, updated_at = datetime('now'), version = version + 1
                 WHERE id = ?
                """, merged.code().strip(), merged.name().strip(),
                merged.poolType().trim().toUpperCase(Locale.ROOT), trim(merged.infraId()),
                merged.reservedRatio(), merged.borrowThreshold(), merged.maxBorrowMinutes(),
                Boolean.TRUE.equals(merged.preemptEnabled()) ? 1 : 0,
                Boolean.TRUE.equals(merged.enabled()) ? 1 : 0,
                trim(merged.description()), id);
        Map<String, Object> after = getPool(id);
        audit.record(http, "COMPUTE_POOL_UPDATE", "COMPUTE_POOL", id, before, after);
        return after;
    }

    @DeleteMapping("/pools/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deletePool(@PathVariable String id, HttpServletRequest http) {
        Map<String, Object> before = getPool(id);
        jdbc.update("DELETE FROM sys_compute_pool WHERE id = ?", id);
        audit.record(http, "COMPUTE_POOL_DELETE", "COMPUTE_POOL", id, before, null);
    }

    // ==================== 加速卡型号与 κ 系数标定 (UI-12) ====================

    @GetMapping("/gpu-models")
    public List<Map<String, Object>> listGpuModels() {
        return jdbc.queryForList("""
                SELECT * FROM sys_gpu_model
                 ORDER BY is_baseline DESC, kappa DESC, model_code
                """);
    }

    @PostMapping("/gpu-models")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> createGpuModel(@RequestBody GpuModelRequest request, HttpServletRequest http) {
        validateGpu(request);
        String id = UUID.randomUUID().toString();
        double alpha = request.alpha() == null ? 0.45 : request.alpha();
        double beta = request.beta() == null ? 0.35 : request.beta();
        double gamma = request.gamma() == null ? 0.20 : request.gamma();
        validateWeights(alpha, beta, gamma);

        boolean baseline = Boolean.TRUE.equals(request.isBaseline());
        if (baseline) {
            jdbc.update("UPDATE sys_gpu_model SET is_baseline = 0");
        }
        jdbc.update("""
                INSERT INTO sys_gpu_model(id, model_code, name, vendor, fp16_tflops, vram_gb,
                                          bandwidth_gbps, alpha, beta, gamma, is_baseline, kappa,
                                          enabled, created_at, updated_at, version)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 1.0, ?, datetime('now'), datetime('now'), 0)
                """, id, request.modelCode().strip().toUpperCase(Locale.ROOT), request.name().strip(),
                request.vendor() == null || request.vendor().isBlank() ? "NVIDIA" : request.vendor().strip().toUpperCase(Locale.ROOT),
                request.fp16Tflops(), request.vramGb(), request.bandwidthGbps(),
                alpha, beta, gamma, baseline ? 1 : 0, Boolean.FALSE.equals(request.enabled()) ? 0 : 1);
        recalculateAllKappa();
        Map<String, Object> created = getGpu(id);
        audit.record(http, "GPU_MODEL_CREATE", "GPU_MODEL", id, null, created);
        return created;
    }

    @PutMapping("/gpu-models/{id}")
    public Map<String, Object> updateGpuModel(@PathVariable String id,
                                              @RequestBody GpuModelRequest request,
                                              HttpServletRequest http) {
        Map<String, Object> before = getGpu(id);
        GpuModelRequest merged = new GpuModelRequest(
                request.modelCode() == null ? String.valueOf(before.get("model_code")) : request.modelCode(),
                request.name() == null ? String.valueOf(before.get("name")) : request.name(),
                request.vendor() == null ? String.valueOf(before.get("vendor")) : request.vendor(),
                request.fp16Tflops() == null ? ((Number) before.get("fp16_tflops")).doubleValue() : request.fp16Tflops(),
                request.vramGb() == null ? ((Number) before.get("vram_gb")).doubleValue() : request.vramGb(),
                request.bandwidthGbps() == null ? ((Number) before.get("bandwidth_gbps")).doubleValue() : request.bandwidthGbps(),
                request.alpha() == null ? ((Number) before.get("alpha")).doubleValue() : request.alpha(),
                request.beta() == null ? ((Number) before.get("beta")).doubleValue() : request.beta(),
                request.gamma() == null ? ((Number) before.get("gamma")).doubleValue() : request.gamma(),
                request.isBaseline() == null ? ((Number) before.get("is_baseline")).intValue() == 1 : request.isBaseline(),
                request.enabled() == null ? ((Number) before.get("enabled")).intValue() == 1 : request.enabled());
        validateGpu(merged);
        validateWeights(merged.alpha(), merged.beta(), merged.gamma());
        if (Boolean.TRUE.equals(merged.isBaseline())) {
            jdbc.update("UPDATE sys_gpu_model SET is_baseline = 0 WHERE id <> ?", id);
        }
        jdbc.update("""
                UPDATE sys_gpu_model
                   SET model_code = ?, name = ?, vendor = ?, fp16_tflops = ?, vram_gb = ?,
                       bandwidth_gbps = ?, alpha = ?, beta = ?, gamma = ?, is_baseline = ?,
                       enabled = ?, updated_at = datetime('now'), version = version + 1
                 WHERE id = ?
                """, merged.modelCode().strip().toUpperCase(Locale.ROOT), merged.name().strip(),
                merged.vendor().strip().toUpperCase(Locale.ROOT),
                merged.fp16Tflops(), merged.vramGb(), merged.bandwidthGbps(),
                merged.alpha(), merged.beta(), merged.gamma(),
                Boolean.TRUE.equals(merged.isBaseline()) ? 1 : 0,
                Boolean.TRUE.equals(merged.enabled()) ? 1 : 0, id);
        recalculateAllKappa();
        Map<String, Object> after = getGpu(id);
        audit.record(http, "GPU_MODEL_UPDATE", "GPU_MODEL", id, before, after);
        return after;
    }

    @PostMapping("/gpu-models/recalibrate")
    public List<Map<String, Object>> recalibrate(HttpServletRequest http) {
        recalculateAllKappa();
        List<Map<String, Object>> all = listGpuModels();
        audit.record(http, "GPU_MODEL_RECALIBRATE", "GPU_MODEL", "all", null,
                Map.of("count", all.size()));
        return all;
    }

    @DeleteMapping("/gpu-models/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteGpuModel(@PathVariable String id, HttpServletRequest http) {
        Map<String, Object> before = getGpu(id);
        if (((Number) before.get("is_baseline")).intValue() == 1) {
            throw new ApiException(HttpStatus.CONFLICT, "不能删除基准加速卡型号，请先将其他型号设为基准");
        }
        jdbc.update("DELETE FROM sys_gpu_model WHERE id = ?", id);
        audit.record(http, "GPU_MODEL_DELETE", "GPU_MODEL", id, before, null);
    }

    private void recalculateAllKappa() {
        List<Map<String, Object>> models = jdbc.queryForList("SELECT * FROM sys_gpu_model");
        if (models.isEmpty()) {
            return;
        }
        Map<String, Object> base = models.stream()
                .filter(m -> ((Number) m.get("is_baseline")).intValue() == 1)
                .findFirst()
                .orElse(models.get(0));
        double c0 = ((Number) base.get("fp16_tflops")).doubleValue();
        double m0 = ((Number) base.get("vram_gb")).doubleValue();
        double b0 = ((Number) base.get("bandwidth_gbps")).doubleValue();

        for (Map<String, Object> model : models) {
            double ci = ((Number) model.get("fp16_tflops")).doubleValue();
            double mi = ((Number) model.get("vram_gb")).doubleValue();
            double bi = ((Number) model.get("bandwidth_gbps")).doubleValue();
            double alpha = ((Number) model.get("alpha")).doubleValue();
            double beta = ((Number) model.get("beta")).doubleValue();
            double gamma = ((Number) model.get("gamma")).doubleValue();
            double kappa = alpha * (ci / c0) + beta * (mi / m0) + gamma * (bi / b0);
            double rounded = BigDecimal.valueOf(kappa).setScale(4, RoundingMode.HALF_UP).doubleValue();
            jdbc.update("UPDATE sys_gpu_model SET kappa = ?, updated_at = datetime('now') WHERE id = ?",
                    rounded, model.get("id"));
        }
    }

    private void validatePool(PoolRequest r) {
        if (r == null || r.code() == null || r.code().isBlank() || r.name() == null || r.name().isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "算力池编码与名称不能为空");
        }
        String type = r.poolType() == null ? "" : r.poolType().trim().toUpperCase(Locale.ROOT);
        if (!POOL_TYPES.contains(type)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "算力池类型必须为 TEACHING、RESEARCH 或 SHARED");
        }
        if (r.reservedRatio() != null && (r.reservedRatio() < 0 || r.reservedRatio() > 1)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "预留比例必须在 0~1 之间");
        }
        if (r.borrowThreshold() != null && (r.borrowThreshold() < 0 || r.borrowThreshold() > 1)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "借用阈值必须在 0~1 之间");
        }
    }

    private void validateGpu(GpuModelRequest r) {
        if (r == null || r.modelCode() == null || r.modelCode().isBlank()
                || r.name() == null || r.name().isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "加速卡型号编码与名称不能为空");
        }
        if (r.fp16Tflops() == null || r.fp16Tflops() <= 0
                || r.vramGb() == null || r.vramGb() <= 0
                || r.bandwidthGbps() == null || r.bandwidthGbps() <= 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "半精度算力、显存容量与显存带宽必须大于 0");
        }
    }

    private void validateWeights(double alpha, double beta, double gamma) {
        if (alpha < 0 || beta < 0 || gamma < 0 || Math.abs((alpha + beta + gamma) - 1.0) > 0.001) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "κ 当量权重必须满足 α + β + γ = 1 且非负");
        }
    }

    private Map<String, Object> getPool(String id) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT p.*, i.name AS infra_name, i.kind AS infra_kind
                  FROM sys_compute_pool p
                  LEFT JOIN sys_infra i ON i.id = p.infra_id
                 WHERE p.id = ?
                """, id);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "算力池不存在");
        }
        return new LinkedHashMap<>(rows.get(0));
    }

    private Map<String, Object> getGpu(String id) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM sys_gpu_model WHERE id = ?", id);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "加速卡型号不存在");
        }
        return new LinkedHashMap<>(rows.get(0));
    }

    private String trim(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
