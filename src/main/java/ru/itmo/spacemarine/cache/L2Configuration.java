package ru.itmo.spacemarine.cache;

import org.eclipse.persistence.config.SessionCustomizer;
import org.eclipse.persistence.internal.identitymaps.CacheKey;
import org.eclipse.persistence.sessions.Session;
import org.eclipse.persistence.sessions.SessionEvent;
import org.eclipse.persistence.sessions.SessionEventAdapter;
import org.infinispan.Cache;
import org.infinispan.configuration.cache.CacheMode;
import org.infinispan.configuration.cache.ConfigurationBuilder;
import org.infinispan.configuration.cache.StorageType;
import org.infinispan.manager.DefaultCacheManager;
import ru.itmo.spacemarine.model.Coordinates;

public class L2Configuration implements SessionCustomizer {

    private static final String CACHE_PROPERTY = L2Configuration.class.getName();
    private static final String CACHE_NAME = "coordinates-l2";

    @Override
    public void customize(Session session) {
        ConfigurationBuilder configuration = new ConfigurationBuilder();
        configuration.clustering().cacheMode(CacheMode.LOCAL);
        configuration.memory().storage(StorageType.HEAP);
        configuration.statistics().enable();

        var manager = new DefaultCacheManager();
        try {
            manager.defineConfiguration(CACHE_NAME, configuration.build());
            session.setProperty(CACHE_PROPERTY, manager.<Object, CacheKey>getCache(CACHE_NAME));
            session.getDescriptor(Coordinates.class).setIdentityMapClass(InfinispanIdentityMap.class);
            session.getEventManager().addListener(new SessionEventAdapter() {
                @Override
                public void postLogout(SessionEvent event) {
                    manager.stop();
                }
            });
        } catch (RuntimeException | Error failure) {
            manager.stop();
            throw failure;
        }
    }

    @SuppressWarnings("unchecked")
    static Cache<Object, CacheKey> cache(Session session) {
        return (Cache<Object, CacheKey>) session.getProperty(CACHE_PROPERTY);
    }
}
