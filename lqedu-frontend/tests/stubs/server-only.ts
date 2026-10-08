/**
 * vitest 用的空桩：Next 运行时把 `server-only` 解析为空模块（构建期守卫，
 * 客户端条件引入会报错）；node 单测环境没有这层解析，由 vitest.config.mts
 * 将该包名别名到本文件，server-only 模块才可被导入单测。
 */
export {};
