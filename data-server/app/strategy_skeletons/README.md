# strategy-custom-v1 开发资源

五份固定单文件骨架覆盖四阶段和完整策略；框架 strategy-custom-v1，声明 strategy-declaration-v1，SDK1.0.0，Python3.11.15。接口为 validate_parameters(parameters)、initialize(context, parameters)、on_event(context, parameters, state, sdk)、finish(context, state)；均为同步无缺省参数函数。只允许标准库，不安装第三方包。

通用参数类型/默认/依赖先在受信侧校验，自定义业务校验始终隔离。context及参数只读，状态每次重新创建，on_event必须返回output/state/evidence。SDK.read(asset, field, as_of)只支持受信样例资产、close字段和固定逻辑时间；单次最多64次读取，其他请求拒绝。无连接/SQL/路径API。完整策略只做平台基础输出校验，其他投资限制由实现负责。

安全限额、两端授权、样例限制及响应协议见 docs/contracts/strategy-custom-check-v1.md。骨架是开发资源，不是S-02业务模板；检查通过不生成可发布版本或授权正式运行。
