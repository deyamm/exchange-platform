package com.exchange.platform.research.service.support;

import com.exchange.platform.common.core.exception.BusinessException;

/** 派生身份无持久主档且不随管理方式/策略版本变化；P写入口共享此守卫。 */
public final class AccountPortfolioIdentity {
    private static final String PREFIX = "ACCOUNT:";

    /** 工具类不创建状态。 */
    private AccountPortfolioIdentity() {
    }

    /** 与服务器生成的PORT身份处于不相交命名空间。 */
    public static boolean isAccount(String id) {
        return id != null && id.startsWith(PREFIX);
    }

    /** 由H原身份稳定派生；不创建P成员账/主档。 */
    public static String of(String accountId) {
        return PREFIX + accountId;
    }

    /** 只解码身份，实际归属/存在性仍由H服务复核。 */
    public static String accountId(String id) {
        if (!isAccount(id) || !id.substring(PREFIX.length()).matches("[A-Za-z0-9-]{1,64}")) {
            throw new BusinessException(40001, "账户组合身份非法");
        }
        return id.substring(PREFIX.length());
    }

    /** 服务层拒绝伪造HTTP及进程内对派生身份的独立组合操作。 */
    public static void requireIndependent(String id) {
        if (isAccount(id)) {
            throw new BusinessException(40001, "账户组合只读，请通过H账户处理原业务");
        }
    }
}
