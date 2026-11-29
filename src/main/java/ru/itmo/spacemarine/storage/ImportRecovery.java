package ru.itmo.spacemarine.storage;

import jakarta.ejb.Schedule;
import jakarta.ejb.Singleton;
import jakarta.ejb.TransactionAttribute;
import jakarta.ejb.TransactionAttributeType;
import jakarta.inject.Inject;
import ru.itmo.spacemarine.service.ImportHistoryService;

import java.time.ZonedDateTime;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

@Singleton
@TransactionAttribute(TransactionAttributeType.NOT_SUPPORTED)
public class ImportRecovery {

    private static final Logger LOG = Logger.getLogger(ImportRecovery.class.getName());

    @Inject
    private ImportHistoryService history;

    @Schedule(hour = "*", minute = "*", second = "0", persistent = false)
    public void recover() {
        ZonedDateTime cutoff = ZonedDateTime.now().minusMinutes(5);
        List<Integer> candidates;
        try {
            candidates = history.recoveryCandidates(cutoff);
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "Не удалось прочитать журнал восстановления импорта", e);
            return;
        }
        for (int id : candidates) {
            try {
                history.fail(id, "Импорт прерван, транзакция не зафиксирована", true);
                history.cleanFailed(id, cutoff);
            } catch (RuntimeException e) {
                LOG.log(Level.WARNING, "Восстановление импорта будет повторено: " + id, e);
            }
        }
    }
}
