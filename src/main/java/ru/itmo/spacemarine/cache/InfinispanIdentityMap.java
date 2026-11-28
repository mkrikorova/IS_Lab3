package ru.itmo.spacemarine.cache;

import org.eclipse.persistence.descriptors.ClassDescriptor;
import org.eclipse.persistence.internal.identitymaps.FullIdentityMap;
import org.eclipse.persistence.internal.sessions.AbstractSession;

/** EclipseLink manages CacheKey locking and invalidation. Infinispan stores the shared entries. */
public class InfinispanIdentityMap extends FullIdentityMap {

    public InfinispanIdentityMap(int size, ClassDescriptor descriptor, AbstractSession session, boolean isolated) {
        super(size, descriptor, session, isolated);
        if (!isolated) {
            setCacheKeys(L2Configuration.cache(session));
        }
    }
}
