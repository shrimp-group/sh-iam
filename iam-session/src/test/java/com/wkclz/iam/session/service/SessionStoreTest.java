package com.wkclz.iam.session.service;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.TypeReference;
import com.wkclz.iam.session.bean.Session;
import com.wkclz.iam.session.enums.AuthType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("SessionStore 会话持久化 — metadata 扩展属性")
class SessionStoreTest {

    @Mock
    private StringRedisTemplate stringRedisTemplate;
    @Mock
    private HashOperations<String, Object, Object> hashOperations;

    @Captor
    private ArgumentCaptor<Map<String, String>> fieldsCaptor;

    private SessionStore sessionStore;

    @BeforeEach
    void setUp() {
        sessionStore = new SessionStore(stringRedisTemplate);
    }

    private Session buildSession(String sessionId, String subjectId) {
        Session session = new Session();
        session.setSessionId(sessionId);
        session.setSubjectId(subjectId);
        session.setAuthType(AuthType.PASSWORD);
        session.setCreateTime(1700000000000L);
        session.setExpireTime(1700008640000L);
        session.setRedisExpireTime(1700003600000L);
        session.setLastRenewalTime(1700000000000L);
        return session;
    }

    @Nested
    @DisplayName("会话保存")
    class Save {

        @Test
        @DisplayName("save 携带 metadata → putAll 的 fields 含 metadata 键且 JSON 反解后内容一致")
        void shouldPersistMetadataOnSave() {
            when(stringRedisTemplate.opsForHash()).thenReturn(hashOperations);
            Session session = buildSession("sid_s1", "user_s1");
            session.addMetadata("mfaVerified", "1");
            session.addMetadata("role", "admin");

            sessionStore.save(session, 3600L);

            verify(hashOperations).putAll(eq(SessionStore.KEY_PREFIX + "sid_s1"), fieldsCaptor.capture());
            Map<String, String> fields = fieldsCaptor.getValue();
            assertTrue(fields.containsKey("metadata"), "fields 应包含 metadata 键");
            Map<String, String> parsed = JSON.parseObject(
                fields.get("metadata"), new TypeReference<Map<String, String>>() {});
            assertEquals(2, parsed.size());
            assertEquals("1", parsed.get("mfaVerified"));
            assertEquals("admin", parsed.get("role"));
        }

        @Test
        @DisplayName("save metadata 为空 map → fields 不含 metadata 键")
        void shouldNotPersistEmptyMetadata() {
            when(stringRedisTemplate.opsForHash()).thenReturn(hashOperations);
            Session session = buildSession("sid_s2", "user_s2");
            session.setMetadata(new LinkedHashMap<>());

            sessionStore.save(session, 3600L);

            verify(hashOperations).putAll(eq(SessionStore.KEY_PREFIX + "sid_s2"), fieldsCaptor.capture());
            assertFalse(fieldsCaptor.getValue().containsKey("metadata"), "空 metadata 不应写入 fields");
        }
    }

    @Nested
    @DisplayName("会话读取")
    class Get {

        @Test
        @DisplayName("get 存在 metadata 字段 → Session.metadata 正确还原（含多键值对）")
        void shouldRestoreMetadataOnGet() {
            when(stringRedisTemplate.opsForHash()).thenReturn(hashOperations);
            Map<Object, Object> entries = new LinkedHashMap<>();
            entries.put("sessionId", "sid_g1");
            entries.put("subjectId", "user_g1");
            entries.put("authType", "PASSWORD");
            entries.put("metadata", "{\"mfaVerified\":\"1\",\"role\":\"admin\"}");
            when(hashOperations.entries(SessionStore.KEY_PREFIX + "sid_g1")).thenReturn(entries);

            Session session = sessionStore.get("sid_g1");

            assertNotNull(session);
            assertNotNull(session.getMetadata(), "metadata 不应为 null");
            assertEquals(2, session.getMetadata().size());
            assertEquals("1", session.getMetadata().get("mfaVerified"));
            assertEquals("admin", session.getMetadata().get("role"));
        }

        @Test
        @DisplayName("get 无 metadata 字段（旧会话兼容）→ metadata 为空 map，不抛异常")
        void shouldReturnEmptyMetadataWhenAbsent() {
            when(stringRedisTemplate.opsForHash()).thenReturn(hashOperations);
            Map<Object, Object> entries = new LinkedHashMap<>();
            entries.put("sessionId", "sid_g2");
            entries.put("subjectId", "user_g2");
            when(hashOperations.entries(SessionStore.KEY_PREFIX + "sid_g2")).thenReturn(entries);

            Session session = sessionStore.get("sid_g2");

            assertNotNull(session);
            assertEquals("user_g2", session.getSubjectId());
            assertNotNull(session.getMetadata());
            assertTrue(session.getMetadata().isEmpty(), "旧会话 metadata 应为空 map");
        }

        @Test
        @DisplayName("get metadata 为损坏 JSON → 不抛异常，其余字段正常返回")
        void shouldNotThrowWhenMetadataCorrupted() {
            when(stringRedisTemplate.opsForHash()).thenReturn(hashOperations);
            Map<Object, Object> entries = new LinkedHashMap<>();
            entries.put("sessionId", "sid_g3");
            entries.put("subjectId", "user_g3");
            entries.put("metadata", "not-json");
            when(hashOperations.entries(SessionStore.KEY_PREFIX + "sid_g3")).thenReturn(entries);

            Session session = sessionStore.get("sid_g3");

            assertNotNull(session);
            assertEquals("user_g3", session.getSubjectId(), "metadata 损坏不影响其余字段");
            assertNotNull(session.getMetadata());
            assertTrue(session.getMetadata().isEmpty(), "损坏 metadata 解析失败后保持空 map");
        }
    }

    @Nested
    @DisplayName("更新扩展属性")
    class UpdateMetadata {

        @Test
        @DisplayName("updateMetadata 正常调用 → HSET metadata 单字段")
        void shouldUpdateMetadata() {
            when(stringRedisTemplate.opsForHash()).thenReturn(hashOperations);
            Map<String, String> metadata = new LinkedHashMap<>();
            metadata.put("mfaVerified", "1");
            metadata.put("role", "admin");

            sessionStore.updateMetadata("sid_u1", metadata);

            verify(hashOperations).put(
                SessionStore.KEY_PREFIX + "sid_u1", "metadata", "{\"mfaVerified\":\"1\",\"role\":\"admin\"}");
        }

        @Test
        @DisplayName("updateMetadata sessionId 为 null 或 metadata 为 null → 不产生任何 Redis 交互")
        void shouldSkipWhenNullArgs() {
            sessionStore.updateMetadata(null, Map.of("mfaVerified", "1"));
            sessionStore.updateMetadata("sid_u2", null);

            verifyNoInteractions(stringRedisTemplate, hashOperations);
        }
    }

}
