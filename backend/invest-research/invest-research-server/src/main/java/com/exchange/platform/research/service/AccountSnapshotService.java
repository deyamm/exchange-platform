package com.exchange.platform.research.service;

import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.research.api.request.AccountSnapshotCorrectionRequest;
import com.exchange.platform.research.api.request.AccountSnapshotRequest;
import com.exchange.platform.research.api.response.AccountSnapshotView;
import java.time.LocalDate;
import java.util.List;

/** H日终原事实及显式修订边界；不拥有收益、P视图或B运行状态。 */
public interface AccountSnapshotService {
    /** H-07有界原读每日最新指针（含失效），不返回旧修订充当有效日。 */
    List<AccountSnapshotView> series(String accountId, LocalDate start, LocalDate end);

    /** 按受信历史尝试读取H原序列，独立于DAILY账户守卫。 */
    List<AccountSnapshotView> historicalSeries(AccountService.HistoricalContext context, String accountId,
        LocalDate start, LocalDate end);

    /** 同账户一致账务水位形成日终快照，同状态请求返回同一版本。 */
    AccountSnapshotView form(String accountId, AccountSnapshotRequest request);

    /** 仅供受信回测尝试在逻辑收盘时点形成历史账户日终；普通HTTP不暴露。 */
    AccountSnapshotView formHistorical(AccountService.HistoricalContext context, String accountId, String eventId,
        LocalDate tradeDate);

    /** 以最新修订为前版重新估值原输入，保留原因并使后续日期待复核。 */
    AccountSnapshotView correct(String accountId, String snapshotId, AccountSnapshotCorrectionRequest request);

    /** 按交易日可选过滤，分页返回各原版本摘要。 */
    PageResult<AccountSnapshotView> page(String accountId, LocalDate tradeDate, int pageNo, int pageSize);

    /** 仅从持久化读取指定原版及明细，不同步账户或请求行情。 */
    AccountSnapshotView get(String accountId, String snapshotId);

    /** 复用已有可信历史上下文，普通用户HTTP不能查询历史账户快照。 */
    AccountSnapshotView historical(AccountService.HistoricalContext context, String accountId, String snapshotId);
}
