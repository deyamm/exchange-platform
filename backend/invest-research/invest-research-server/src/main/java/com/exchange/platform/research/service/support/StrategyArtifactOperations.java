package com.exchange.platform.research.service.support;

import java.util.Collection;
import java.util.TreeSet;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.util.IdGenerator;
import com.exchange.platform.research.mapper.StrategyArtifactCleanupMapper;

/** Durable, source-free pins fence remote execution without keeping a database transaction open. */
@Component
public class StrategyArtifactOperations {
    private final StrategyArtifactCleanupMapper mapper;
    private final TransactionTemplate transaction;

    /** Each pin is independently committed before any bytes reach a remote execution boundary. */
    public StrategyArtifactOperations(StrategyArtifactCleanupMapper mapper, PlatformTransactionManager manager) {
        this.mapper = mapper;
        transaction = new TransactionTemplate(manager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** Unknown transport outcomes leave a pin; elapsed wall time alone cannot prove remote exit. */
    public String begin(Collection<String> digests) {
        TreeSet<String> ordered = new TreeSet<>(digests);
        if (ordered.isEmpty() || ordered.size() > 2052 || ordered.stream().anyMatch(d -> !d.matches("[a-f0-9]{64}"))) {
            throw new BusinessException(40001, "执行摘要集合非法");
        }
        return transaction.execute(status -> {
            mapper.lockArtifactGate();
            String id = IdGenerator.generate("SAO");
            for (String digest : ordered) {
                if (mapper.cleaned(digest) != 0) {
                    throw new BusinessException(40901, "ARTIFACT_CLEANED：代码已清理，不能执行或重新接入");
                }
                mapper.pin(id, digest);
            }
            return id;
        });
    }

    /** Call only after a response proves the remote request has finished, including process reclamation. */
    public void completed(String id) {
        transaction.executeWithoutResult(status -> {
            mapper.lockArtifactGate();
            mapper.unpin(id);
        });
    }
}
