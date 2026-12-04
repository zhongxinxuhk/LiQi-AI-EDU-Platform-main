package cn.sec.hn.lqedu.provider;

import java.util.List;

/**
 * 算力供给 SPI（TD §6.4）。
 *
 * <p>上层只依赖本接口，不出现 provider 类型分支；新增算力类型只扩展实现。
 */
public interface ComputeProvider {

    ProviderType type();

    ResourceView inventory(PoolRef pool);

    List<NodeSnapshot> nodes();

    LaunchResult launch(LaunchSpec spec);

    void stop(InstanceRef ref);

    void destroy(InstanceRef ref);

    Endpoint expose(InstanceRef ref);

    void drain(NodeRef ref);

    List<ImageRef> images();

    ProviderHealth health();
}
