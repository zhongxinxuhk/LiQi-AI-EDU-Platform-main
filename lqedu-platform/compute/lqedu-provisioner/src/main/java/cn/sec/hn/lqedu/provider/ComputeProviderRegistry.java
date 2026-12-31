package cn.sec.hn.lqedu.provider;

import cn.sec.hn.lqedu.common.error.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 算力供给器 SPI 注册表（TD §6.4）。
 *
 * <p>上层按 {@link ProviderType} 动态路由到实现类，不在业务代码中写 {@code if (provider == OPENSTACK)} 分支。</p>
 */
@Component
public class ComputeProviderRegistry {

    private final Map<ProviderType, ComputeProvider> providers = new EnumMap<>(ProviderType.class);

    public ComputeProviderRegistry(List<ComputeProvider> implementations) {
        for (ComputeProvider impl : implementations) {
            providers.put(impl.type(), impl);
        }
    }

    public ComputeProvider require(String typeName) {
        if (typeName == null || typeName.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "provider 类型不能为空");
        }
        ProviderType parsed;
        try {
            parsed = ProviderType.valueOf(typeName.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "不支持的算力供给器类型：" + typeName);
        }
        ComputeProvider found = providers.get(parsed);
        if (found == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "未注册该算力供给器实现：" + parsed);
        }
        return found;
    }

    public List<ComputeProvider> all() {
        return List.copyOf(providers.values());
    }
}
