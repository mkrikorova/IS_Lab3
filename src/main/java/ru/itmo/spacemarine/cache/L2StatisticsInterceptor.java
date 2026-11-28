package ru.itmo.spacemarine.cache;

import jakarta.annotation.Priority;
import jakarta.interceptor.AroundInvoke;
import jakarta.interceptor.Interceptor;
import jakarta.interceptor.InvocationContext;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.eclipse.persistence.sessions.server.ServerSession;

import java.util.logging.Logger;

@LogL2Statistics
@Interceptor
@Priority(Interceptor.Priority.APPLICATION)
public class L2StatisticsInterceptor {

    private static final Logger LOG = Logger.getLogger(L2StatisticsInterceptor.class.getName());
    private static final boolean ENABLED = Boolean.parseBoolean(System.getenv("L2_LOG_STATS"));

    @PersistenceContext(unitName = "spacemarinePU")
    private EntityManager em;

    @AroundInvoke
    public Object logStatistics(InvocationContext context) throws Exception {
        Object result = context.proceed();
        if (ENABLED) {
            var stats = L2Configuration.cache(em.unwrap(ServerSession.class)).getAdvancedCache().getStats();
            LOG.info(() -> "Coordinates L2 cache hits=" + stats.getHits() + " misses=" + stats.getMisses());
        }
        return result;
    }
}
