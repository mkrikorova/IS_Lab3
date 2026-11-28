package ru.itmo.spacemarine.tx;

import jakarta.annotation.Resource;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.transaction.TransactionSynchronizationRegistry;

import java.sql.SQLException;

/** Работа с текущей JTA-транзакцией: уровень изоляции и распознавание конфликтов сериализации. */
@ApplicationScoped
public class IsolationSupport {

    private static final String SERIALIZABLE_KEY = IsolationSupport.class.getName() + ".serializable";

    @PersistenceContext(unitName = "spacemarinePU")
    private EntityManager em;

    @Resource
    private TransactionSynchronizationRegistry registry;

    public boolean inTransaction() {
        return registry.getTransactionKey() != null;
    }

    /**
     * Перевести текущую транзакцию в SERIALIZABLE. В PostgreSQL SET TRANSACTION должен быть
     * первым оператором транзакции, поэтому SerializableTxRunner вызывает его сразу после begin.
     * Действует только до конца этой транзакции — соединение возвращается в пул
     * с уровнем по умолчанию (READ COMMITTED), остальные операции не затрагиваются.
     * Повторный вызов в той же транзакции ничего не делает.
     */
    public void ensureSerializable() {
        if (!inTransaction()) {
            throw new IllegalStateException("SERIALIZABLE можно включить только внутри транзакции");
        }
        if (registry.getResource(SERIALIZABLE_KEY) != null) {
            return;
        }
        em.createNativeQuery("SET TRANSACTION ISOLATION LEVEL SERIALIZABLE").executeUpdate();
        registry.putResource(SERIALIZABLE_KEY, Boolean.TRUE);
    }

    /** Повторяем только подтверждённый PostgreSQL откат из-за конкуренции. */
    public static boolean isRetryable(Throwable e) {
        for (Throwable t = e; t != null; t = next(t)) {
            if (t instanceof SQLException sql) {
                for (SQLException cause = sql; cause != null; cause = cause.getNextException()) {
                    if ("40001".equals(cause.getSQLState()) || "40P01".equals(cause.getSQLState())) {
                        return true;
                    }
                }
            }
            String message = t.getMessage();
            if (message != null && (message.contains("could not serialize access")
                    || message.contains("deadlock detected"))) {
                return true;
            }
        }
        return false;
    }

    /** Цепочка классов исключения для журнала: «TransactionalException ← RollbackException ← PSQLException». */
    public static String describe(Throwable e) {
        StringBuilder sb = new StringBuilder();
        for (Throwable t = e; t != null; t = next(t)) {
            if (sb.length() > 0) sb.append(" ← ");
            sb.append(t.getClass().getSimpleName());
            if (t instanceof SQLException sql) sb.append('[').append(sql.getSQLState()).append(']');
        }
        return sb.toString();
    }

    private static Throwable next(Throwable t) {
        Throwable c = t.getCause();
        if (c == null && t instanceof SQLException sql) {
            c = sql.getNextException();
        }
        return c == t ? null : c;
    }
}
