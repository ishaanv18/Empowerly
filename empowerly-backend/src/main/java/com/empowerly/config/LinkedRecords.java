package com.empowerly.config;

import java.util.HashMap;
import java.util.Map;

import org.aopalliance.intercept.MethodInterceptor;
import org.bson.Document;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.mongodb.MongoDatabaseFactory;
import org.springframework.data.mongodb.core.convert.DefaultDbRefResolver;
import org.springframework.data.mongodb.core.convert.MappingMongoConverter;
import org.springframework.data.mongodb.core.convert.MongoCustomConversions;
import org.springframework.data.mongodb.core.mapping.MongoMappingContext;
import org.springframework.data.repository.core.support.RepositoryFactoryBeanSupport;

import com.mongodb.DBRef;

/**
 * Attendance and leave point at a person, and Spring asks the database for that person again on every row.
 * Here each one is fetched once per repository call. Nothing is kept after the call, so names and roles are never old.
 */
@Configuration
public class LinkedRecords {

    /** After this many different records from one collection, the rest are fetched together. */
    static final int ONE_BY_ONE = 3;

    private static final ThreadLocal<Map<String, Fetched>> CALL = new ThreadLocal<>();

    private static final class Fetched {
        final Map<Object, Document> byId = new HashMap<>();
        boolean all;
    }

    @Bean
    MappingMongoConverter mappingMongoConverter(MongoDatabaseFactory factory, MongoMappingContext context,
            MongoCustomConversions conversions) {
        MappingMongoConverter converter = new MappingMongoConverter(new OncePerCall(factory), context);
        converter.setCustomConversions(conversions);
        return converter;
    }

    @Bean
    static BeanPostProcessor oneScopePerRepositoryCall() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessBeforeInitialization(Object bean, String name) {
                if (bean instanceof RepositoryFactoryBeanSupport<?, ?, ?> repository) {
                    repository.addRepositoryFactoryCustomizer(factory -> factory.addRepositoryProxyPostProcessor(
                            (proxy, information) -> proxy.addAdvice(SCOPE)));
                }
                return bean;
            }
        };
    }

    static final MethodInterceptor SCOPE = call -> {
        if (CALL.get() != null) {
            return call.proceed();
        }
        CALL.set(new HashMap<>());
        try {
            return call.proceed();
        } finally {
            CALL.remove();
        }
    };

    static class OncePerCall extends DefaultDbRefResolver {

        OncePerCall(MongoDatabaseFactory factory) {
            super(factory);
        }

        @Override
        public Document fetch(DBRef ref) {
            Map<String, Fetched> call = CALL.get();
            if (call == null || ref.getDatabaseName() != null) {
                return super.fetch(ref);
            }
            Fetched known = call.computeIfAbsent(ref.getCollectionName(), c -> new Fetched());
            if (!known.byId.containsKey(ref.getId()) && !known.all) {
                if (known.byId.size() < ONE_BY_ONE) {
                    known.byId.put(ref.getId(), super.fetch(ref));
                } else {
                    getCollection(ref).find().forEach(d -> known.byId.put(d.get("_id"), d));
                    known.all = true;
                }
            }
            return known.byId.get(ref.getId());
        }
    }
}
