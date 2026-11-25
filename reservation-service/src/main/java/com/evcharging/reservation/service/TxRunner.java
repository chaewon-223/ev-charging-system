package com.evcharging.reservation.service;

import com.evcharging.reservation.exception.ApiException;
import java.util.function.Supplier;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** 잠금을 얻은 뒤 최신 값을 읽도록 READ_COMMITTED로 실행하고, 교착 상태면 다시 시도한다. */
@Component
public class TxRunner {
    private static final int MAX_ATTEMPTS = 5;
    private final TransactionTemplate tx;

    public TxRunner(PlatformTransactionManager manager) {
        this.tx = new TransactionTemplate(manager);
        this.tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    public <T> T run(Supplier<T> work) {
        for (int attempt = 1; ; attempt++) {
            try {
                return tx.execute(status -> work.get());
            } catch (ConcurrencyFailureException e) {
                if (attempt == MAX_ATTEMPTS) {
                    throw new ApiException(HttpStatus.CONFLICT, "RESERVATION_CONFLICT",
                            "동시에 처리 중인 요청이 있습니다. 다시 시도하세요.");
                }
            }
        }
    }
}
