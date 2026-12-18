/*
 * SPDX-FileCopyrightText: 2025 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.utils;

import com.google.inject.Provider;
import com.google.inject.Singleton;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import org.apache.log4j.Logger;
import org.eclipse.emf.common.notify.Notification;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.xtext.util.IResourceScopeCache;
import org.eclipse.xtext.util.NonRecursiveEContentAdapter;

// unlike Xtext's OnChangeEvictingCache, a change inside a SelfContainedResource discards only that resource's values
@Singleton
public class OnResourceSetChangeEvictingCache implements IResourceScopeCache {

    private static final Logger logger = Logger.getLogger(OnResourceSetChangeEvictingCache.class);

    @Override
    public void clear(Resource resource) {
        var cacheAdapter = findCacheAdapter(resource.getResourceSet());
        if (cacheAdapter != null) {
            cacheAdapter.clearValues();
        }
    }

    @Override
    public <T> T get(Object key, Resource resource, Provider<T> provider) {
        if (resource == null) {
            return provider.get();
        }
        var adapter = getOrCreate(resource.getResourceSet());
        T element = adapter.internalGet(resource, key);
        if (element == null) {
            element = provider.get();
            adapter.set(resource, key, element);
        }
        if (element == CacheAdapter.EMPTY_VALUE) {
            return null;
        }
        return element;
    }

    public CacheAdapter getOrCreate(ResourceSet resourceSet) {
        CacheAdapter adapter = findCacheAdapter(resourceSet);
        if (adapter == null) {
            adapter = createCacheAdapter();
            resourceSet.eAdapters().add(adapter);
        }
        return adapter;
    }

    protected CacheAdapter findCacheAdapter(ResourceSet resourceSet) {
        return (CacheAdapter) EcoreUtil.getAdapter(resourceSet.eAdapters(), CacheAdapter.class);
    }

    protected CacheAdapter createCacheAdapter() {
        return new CacheAdapter();
    }

    public static class CacheAdapter extends NonRecursiveEContentAdapter {

        private static final Object EMPTY_VALUE = new Object();

        private final Map<Resource, Map<Object, Object>> values;

        private volatile boolean empty = true;

        public CacheAdapter() {
            this(500);
        }

        public CacheAdapter(int initialCapacity) {
            values = new ConcurrentHashMap<>(initialCapacity);
        }

        public void set(Resource resource, Object key, Object value) {
            empty = false;
            values.computeIfAbsent(resource, ignored -> new ConcurrentHashMap<>())
                    .put(key, Objects.requireNonNullElse(value, EMPTY_VALUE));
        }

        private <T> T internalGet(Resource resource, Object key) {
            if (empty) {
                return null;
            }
            var resourceValues = values.get(resource);
            if (resourceValues == null) {
                return null;
            }
            //noinspection unchecked
            return (T) resourceValues.get(key);
        }

        public <T> T get(Resource resource, Object key) {
            T result = internalGet(resource, key);
            if (result != EMPTY_VALUE) {
                return result;
            }
            return null;
        }

        @Override
        public void notifyChanged(Notification notification) {
            super.notifyChanged(notification);
            if (isSemanticStateChange(notification)) {
                if (notification.getNotifier() instanceof EObject object
                        && SelfContainedResource.isMarked(object.eResource())) {
                    values.remove(object.eResource());
                } else {
                    clearValues();
                }
            }
        }

        public void clearValues() {
            if (!empty) {
                values.clear();
                empty = true;
            }
        }

        protected boolean isSemanticStateChange(Notification notification) {
            if (notification.isTouch()) {
                return false;
            }
            if (notification.getNotifier() instanceof Resource) {
                return switch (notification.getFeatureID(Resource.class)) {
                    case Resource.RESOURCE__IS_MODIFIED,
                            Resource.RESOURCE__IS_TRACKING_MODIFICATION,
                            Resource.RESOURCE__TIME_STAMP,
                            Resource.RESOURCE__ERRORS,
                            Resource.RESOURCE__WARNINGS -> false;
                    default -> true;
                };
            }
            return true;
        }

        @Override
        public boolean isAdapterForType(Object type) {
            return type == getClass() || type == OnResourceSetChangeEvictingCache.class || type == CacheAdapter.class;
        }

        @Override
        protected boolean resolve() {
            return false;
        }
    }
}
