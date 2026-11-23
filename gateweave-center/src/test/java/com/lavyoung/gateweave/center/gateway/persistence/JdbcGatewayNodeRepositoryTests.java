package com.lavyoung.gateweave.center.gateway.persistence;

import com.lavyoung.gateweave.center.GateWeaveCenterApplication;
import com.lavyoung.gateweave.center.gateway.application.GatewayNodePageQuery;
import com.lavyoung.gateweave.center.gateway.domain.*;
import com.lavyoung.gateweave.center.gateway.domain.exception.GatewayGroupNotFoundException;
import com.lavyoung.gateweave.center.gateway.domain.exception.GatewayNodeAddressConflictException;
import com.lavyoung.gateweave.center.shared.pagination.PageRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.net.URI;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(classes = GateWeaveCenterApplication.class,
        properties = {"spring.datasource.url=jdbc:h2:mem:gateway-node-repository;MODE=MySQL;DB_CLOSE_DELAY=-1",
                "spring.datasource.username=sa", "spring.datasource.password="})
class JdbcGatewayNodeRepositoryTests {

    private static final Instant FIRST_HEARTBEAT = Instant.parse("2026-10-31T12:00:00Z");
    private static final Instant SECOND_HEARTBEAT = Instant.parse("2026-10-31T12:05:00Z");
    private static final Instant THIRD_HEARTBEAT = Instant.parse("2026-10-31T12:10:00Z");

    private final JdbcGatewayNodeRepository repository;
    private final JdbcTemplate jdbcTemplate;

    @Autowired
    JdbcGatewayNodeRepositoryTests(JdbcGatewayNodeRepository repository, JdbcTemplate jdbcTemplate) {
        this.repository = repository;
        this.jdbcTemplate = jdbcTemplate;
    }

    @BeforeEach
    void deleteGatewayNodes() {
        this.jdbcTemplate.update("DELETE FROM gw_gateway_node");
        this.jdbcTemplate.update("DELETE FROM gw_gateway_group WHERE gateway_group_id <> 'default'");
    }

    @Test
    void shouldRegisterNewGatewayNode() {
        // Given
        GatewayNode node = node("node-1", "Gateway Node 1", "http://127.0.0.1:8081", FIRST_HEARTBEAT);

        // When
        GatewayNodeRegistrationResult result = this.repository.registerOrRefresh(node);

        // Then
        assertThat(result.outcome()).isEqualTo(GatewayNodeRegistrationOutcome.REGISTERED);
        assertThat(result.node()).isEqualTo(node);
        assertThat(nodeCount("node-1")).isEqualTo(1);
    }

    @Test
    void shouldRefreshNodeWithoutResettingCurrentConfigVersion() {
        // Given
        GatewayNode firstNode = node("node-1", "Old Name", "http://127.0.0.1:8081", FIRST_HEARTBEAT);
        this.repository.registerOrRefresh(firstNode);
        this.jdbcTemplate.update("""
                UPDATE gw_gateway_node
                SET current_config_version = 7,
                    status = 'OFFLINE'
                WHERE node_id = 'node-1'
                """);
        GatewayNode refreshedNode = node("node-1", "New Name", "http://127.0.0.1:8082", SECOND_HEARTBEAT);

        // When
        GatewayNodeRegistrationResult result = this.repository.registerOrRefresh(refreshedNode);

        // Then
        assertThat(result.outcome()).isEqualTo(GatewayNodeRegistrationOutcome.REFRESHED);
        assertThat(result.node().registration().nodeName()).isEqualTo("New Name");
        assertThat(result.node().registration().advertisedAddress()).isEqualTo(URI.create("http://127.0.0.1:8082"));
        assertThat(result.node().status()).isEqualTo(GatewayNodeStatus.ONLINE);
        assertThat(result.node().leaseId()).isEqualTo(refreshedNode.leaseId()).isNotEqualTo(firstNode.leaseId());
        assertThat(result.node().lastHeartbeatAt()).isEqualTo(SECOND_HEARTBEAT);
        assertThat(result.node().currentConfigVersion()).isEqualTo(7);
        assertThat(nodeCount("node-1")).isEqualTo(1);
    }

    @Test
    void shouldRejectAddressOwnedByAnotherNode() {
        // Given
        GatewayNode firstNode = node("node-1", "Gateway Node 1", "http://127.0.0.1:8081", FIRST_HEARTBEAT);
        GatewayNode conflictingNode = node("node-2", "Gateway Node 2", "http://127.0.0.1:8081", SECOND_HEARTBEAT);
        this.repository.registerOrRefresh(firstNode);

        // When & Then
        assertThatThrownBy(() -> this.repository.registerOrRefresh(conflictingNode)).isInstanceOfSatisfying(
                GatewayNodeAddressConflictException.class,
                exception -> assertThat(exception.advertisedAddress()).isEqualTo(URI.create("http://127.0.0.1:8081")));
        assertThat(totalNodeCount()).isEqualTo(1);
    }

    @Test
    void shouldRejectNodeAssignedToMissingGatewayGroup() {
        // Given
        GatewayNodeRegistration registration = new GatewayNodeRegistration("node-1", "missing-group", "Gateway Node 1",
                URI.create("http://127.0.0.1:8081"));
        GatewayNode node = GatewayNode.registered(registration, FIRST_HEARTBEAT);

        // When & Then
        assertThatThrownBy(() -> this.repository.registerOrRefresh(node)).isInstanceOfSatisfying(
                GatewayGroupNotFoundException.class,
                exception -> assertThat(exception.gatewayGroupId()).isEqualTo("missing-group"));
        assertThat(totalNodeCount()).isZero();
    }

    @Test
    void shouldRegisterSameNodeIdempotentlyWhenRequestsRace() throws Exception {
        // Given
        GatewayNode node = node("node-1", "Gateway Node 1", "http://127.0.0.1:8081", FIRST_HEARTBEAT);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        try {
            CompletableFuture<GatewayNodeRegistrationResult> first = registerAsync(node, executor, ready, start);
            CompletableFuture<GatewayNodeRegistrationResult> second = registerAsync(node, executor, ready, start);
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();

            // When
            start.countDown();
            GatewayNodeRegistrationOutcome firstOutcome = first.get(5, TimeUnit.SECONDS).outcome();
            GatewayNodeRegistrationOutcome secondOutcome = second.get(5, TimeUnit.SECONDS).outcome();

            // Then
            assertThat(List.of(firstOutcome, secondOutcome)).containsExactlyInAnyOrder(
                    GatewayNodeRegistrationOutcome.REGISTERED, GatewayNodeRegistrationOutcome.REFRESHED);
            assertThat(nodeCount("node-1")).isEqualTo(1);
        } finally {
            start.countDown();
            executor.shutdownNow();
        }
    }

    @Test
    void shouldRenewCurrentOnlineLeaseAndAdvanceConfigurationVersion() {
        // Given
        GatewayNode node = node("node-1", "Gateway Node 1", "http://127.0.0.1:8081", FIRST_HEARTBEAT);
        this.repository.registerOrRefresh(node);
        GatewayNodeHeartbeat heartbeat = new GatewayNodeHeartbeat("node-1", node.leaseId(), SECOND_HEARTBEAT, 7);

        // When
        boolean renewed = this.repository.renewLease(heartbeat);

        // Then
        assertThat(renewed).isTrue();
        Map<String, Object> state = nodeState("node-1");
        assertThat(((Timestamp) state.get("last_heartbeat_at")).toInstant()).isEqualTo(SECOND_HEARTBEAT);
        assertThat(state.get("current_config_version")).isEqualTo(7L);
        assertThat(state.get("status")).isEqualTo(GatewayNodeStatus.ONLINE.name());
    }

    @Test
    void shouldRejectHeartbeatFromLeaseReplacedByRegistration() {
        // Given
        GatewayNode firstNode = node("node-1", "Gateway Node 1", "http://127.0.0.1:8081", FIRST_HEARTBEAT);
        this.repository.registerOrRefresh(firstNode);
        GatewayNode replacement = node("node-1", "Gateway Node 1", "http://127.0.0.1:8081", SECOND_HEARTBEAT);
        this.repository.registerOrRefresh(replacement);
        GatewayNodeHeartbeat staleHeartbeat =
                new GatewayNodeHeartbeat("node-1", firstNode.leaseId(), THIRD_HEARTBEAT, 7);

        // When
        boolean renewed = this.repository.renewLease(staleHeartbeat);

        // Then
        assertThat(renewed).isFalse();
        Map<String, Object> state = nodeState("node-1");
        assertThat(state.get("lease_id")).isEqualTo(replacement.leaseId().toString());
        assertThat(((Timestamp) state.get("last_heartbeat_at")).toInstant()).isEqualTo(SECOND_HEARTBEAT);
        assertThat(state.get("current_config_version")).isEqualTo(0L);
    }

    @Test
    void shouldRejectHeartbeatForOfflineNode() {
        // Given
        GatewayNode node = node("node-1", "Gateway Node 1", "http://127.0.0.1:8081", FIRST_HEARTBEAT);
        this.repository.registerOrRefresh(node);
        this.jdbcTemplate.update("UPDATE gw_gateway_node SET status = 'OFFLINE' WHERE node_id = 'node-1'");
        GatewayNodeHeartbeat heartbeat = new GatewayNodeHeartbeat("node-1", node.leaseId(), SECOND_HEARTBEAT, 7);

        // When
        boolean renewed = this.repository.renewLease(heartbeat);

        // Then
        assertThat(renewed).isFalse();
        Map<String, Object> state = nodeState("node-1");
        assertThat(state.get("status")).isEqualTo(GatewayNodeStatus.OFFLINE.name());
        assertThat(((Timestamp) state.get("last_heartbeat_at")).toInstant()).isEqualTo(FIRST_HEARTBEAT);
        assertThat(state.get("current_config_version")).isEqualTo(0L);
    }

    @Test
    void shouldRejectConfigurationVersionRegression() {
        // Given
        GatewayNode node = node("node-1", "Gateway Node 1", "http://127.0.0.1:8081", FIRST_HEARTBEAT);
        this.repository.registerOrRefresh(node);
        assertThat(this.repository.renewLease(
                new GatewayNodeHeartbeat("node-1", node.leaseId(), SECOND_HEARTBEAT, 7))).isTrue();
        GatewayNodeHeartbeat regressedHeartbeat =
                new GatewayNodeHeartbeat("node-1", node.leaseId(), THIRD_HEARTBEAT, 6);

        // When
        boolean renewed = this.repository.renewLease(regressedHeartbeat);

        // Then
        assertThat(renewed).isFalse();
        Map<String, Object> state = nodeState("node-1");
        assertThat(((Timestamp) state.get("last_heartbeat_at")).toInstant()).isEqualTo(SECOND_HEARTBEAT);
        assertThat(state.get("current_config_version")).isEqualTo(7L);
    }

    @Test
    void shouldReturnFalseWhenHeartbeatNodeDoesNotExist() {
        // Given
        GatewayNodeHeartbeat heartbeat =
                new GatewayNodeHeartbeat("missing-node", UUID.fromString("00000000-0000-0000-0000-000000000001"),
                        FIRST_HEARTBEAT, 0);

        // When
        boolean renewed = this.repository.renewLease(heartbeat);

        // Then
        assertThat(renewed).isFalse();
        assertThat(totalNodeCount()).isZero();
    }

    @Test
    void shouldRejectMissingHeartbeat() {
        // When & Then
        assertThatThrownBy(() -> this.repository.renewLease(null)).isInstanceOf(NullPointerException.class)
                .hasMessage("heartbeat must not be null");
    }

    @Test
    void shouldReleaseCurrentOnlineLeaseIdempotently() {
        // Given
        GatewayNode node = node("node-1", "Gateway Node 1", "http://127.0.0.1:8081", FIRST_HEARTBEAT);
        this.repository.registerOrRefresh(node);

        // When
        boolean released = this.repository.releaseLease("node-1", node.leaseId());
        boolean releasedAgain = this.repository.releaseLease("node-1", node.leaseId());

        // Then
        assertThat(released).isTrue();
        assertThat(releasedAgain).isFalse();
        assertThat(nodeState("node-1").get("status")).isEqualTo(GatewayNodeStatus.OFFLINE.name());
    }

    @Test
    void shouldNotReleaseLeaseReplacedByRegistration() {
        // Given
        GatewayNode firstNode = node("node-1", "Gateway Node 1", "http://127.0.0.1:8081", FIRST_HEARTBEAT);
        this.repository.registerOrRefresh(firstNode);
        GatewayNode replacement = node("node-1", "Gateway Node 1", "http://127.0.0.1:8081", SECOND_HEARTBEAT);
        this.repository.registerOrRefresh(replacement);

        // When
        boolean released = this.repository.releaseLease("node-1", firstNode.leaseId());

        // Then
        assertThat(released).isFalse();
        Map<String, Object> state = nodeState("node-1");
        assertThat(state.get("status")).isEqualTo(GatewayNodeStatus.ONLINE.name());
        assertThat(state.get("lease_id")).isEqualTo(replacement.leaseId().toString());
    }

    @Test
    void shouldRejectMissingLeaseReleaseIdentity() {
        // When & Then
        assertThatThrownBy(() -> this.repository.releaseLease(null, UUID.randomUUID())).isInstanceOf(
                NullPointerException.class).hasMessage("nodeId must not be null");
        assertThatThrownBy(() -> this.repository.releaseLease("node-1", null)).isInstanceOf(NullPointerException.class)
                .hasMessage("leaseId must not be null");
    }

    @Test
    void shouldMarkOnlyExpiredOnlineLeasesOffline() {
        // Given
        GatewayNode expiredNode = node("node-1", "Gateway Node 1", "http://127.0.0.1:8081", FIRST_HEARTBEAT);
        GatewayNode boundaryNode = node("node-2", "Gateway Node 2", "http://127.0.0.1:8082", SECOND_HEARTBEAT);
        GatewayNode activeNode = node("node-3", "Gateway Node 3", "http://127.0.0.1:8083", THIRD_HEARTBEAT);
        GatewayNode offlineNode = node("node-4", "Gateway Node 4", "http://127.0.0.1:8084", FIRST_HEARTBEAT);
        List.of(expiredNode, boundaryNode, activeNode, offlineNode).forEach(this.repository::registerOrRefresh);
        this.jdbcTemplate.update("UPDATE gw_gateway_node SET status = 'OFFLINE' WHERE node_id = 'node-4'");

        // When
        int updated = this.repository.markExpiredLeasesOffline(SECOND_HEARTBEAT);

        // Then
        assertThat(updated).isEqualTo(2);
        assertThat(nodeState("node-1").get("status")).isEqualTo(GatewayNodeStatus.OFFLINE.name());
        assertThat(nodeState("node-2").get("status")).isEqualTo(GatewayNodeStatus.OFFLINE.name());
        assertThat(nodeState("node-3").get("status")).isEqualTo(GatewayNodeStatus.ONLINE.name());
        assertThat(nodeState("node-4").get("status")).isEqualTo(GatewayNodeStatus.OFFLINE.name());
    }

    @Test
    void shouldLeaveOnlineLeaseUnchangedBeforeDeadline() {
        // Given
        GatewayNode node = node("node-1", "Gateway Node 1", "http://127.0.0.1:8081", FIRST_HEARTBEAT);
        this.repository.registerOrRefresh(node);

        // When
        int updated = this.repository.markExpiredLeasesOffline(FIRST_HEARTBEAT.minusNanos(1));

        // Then
        assertThat(updated).isZero();
        assertThat(nodeState("node-1").get("status")).isEqualTo(GatewayNodeStatus.ONLINE.name());
    }

    @Test
    void shouldRejectMissingLeaseExpirationDeadline() {
        // When & Then
        assertThatThrownBy(() -> this.repository.markExpiredLeasesOffline(null)).isInstanceOf(
                NullPointerException.class).hasMessage("heartbeatDeadline must not be null");
    }

    @Test
    void shouldCountAndLoadRequestedNodePageInStableOrder() {
        // Given
        GatewayNode firstNode = node("node-1", "Gateway Node 1", "http://127.0.0.1:8081", FIRST_HEARTBEAT);
        GatewayNode secondNode = node("node-2", "Gateway Node 2", "http://127.0.0.1:8082", SECOND_HEARTBEAT);
        GatewayNode thirdNode = node("node-3", "Gateway Node 3", "http://127.0.0.1:8083", THIRD_HEARTBEAT);
        List.of(firstNode, secondNode, thirdNode).forEach(this.repository::registerOrRefresh);
        GatewayNodePageQuery query = new GatewayNodePageQuery("", "", Set.of(), new PageRequest(2, 2));

        // When
        long count = this.repository.countMatching(query);
        List<GatewayNode> nodes = this.repository.findMatchingPage(query);

        // Then
        assertThat(count).isEqualTo(3);
        assertThat(nodes).extracting(node -> node.registration().nodeId()).containsExactly("node-3");
    }

    @Test
    void shouldApplyNodeGroupAndStatusFilters() {
        // Given
        GatewayNode onlineNode = node("node-1", "Gateway Node 1", "http://127.0.0.1:8081", FIRST_HEARTBEAT);
        GatewayNode offlineNode = node("node-2", "Gateway Node 2", "http://127.0.0.1:8082", SECOND_HEARTBEAT);
        List.of(onlineNode, offlineNode).forEach(this.repository::registerOrRefresh);
        this.jdbcTemplate.update("UPDATE gw_gateway_node SET status = 'OFFLINE' WHERE node_id = 'node-2'");
        GatewayNodePageQuery query = new GatewayNodePageQuery("node-2", "default",
                Set.of(GatewayNodeStatus.OFFLINE), new PageRequest(1, 20));

        // When
        long count = this.repository.countMatching(query);
        List<GatewayNode> nodes = this.repository.findMatchingPage(query);

        // Then
        assertThat(count).isEqualTo(1);
        assertThat(nodes).singleElement().satisfies(node -> {
            assertThat(node.registration().nodeId()).isEqualTo("node-2");
            assertThat(node.registration().gatewayGroupId()).isEqualTo("default");
            assertThat(node.status()).isEqualTo(GatewayNodeStatus.OFFLINE);
        });
    }

    @Test
    void shouldMatchAnyRequestedStatus() {
        // Given
        GatewayNode onlineNode = node("node-1", "Gateway Node 1", "http://127.0.0.1:8081", FIRST_HEARTBEAT);
        GatewayNode offlineNode = node("node-2", "Gateway Node 2", "http://127.0.0.1:8082", SECOND_HEARTBEAT);
        List.of(onlineNode, offlineNode).forEach(this.repository::registerOrRefresh);
        this.jdbcTemplate.update("UPDATE gw_gateway_node SET status = 'OFFLINE' WHERE node_id = 'node-2'");
        GatewayNodePageQuery query = new GatewayNodePageQuery("", "default",
                Set.of(GatewayNodeStatus.ONLINE, GatewayNodeStatus.OFFLINE), new PageRequest(1, 20));

        // When & Then
        assertThat(this.repository.countMatching(query)).isEqualTo(2);
        assertThat(this.repository.findMatchingPage(query)).extracting(node -> node.registration().nodeId())
                .containsExactly("node-1", "node-2");
    }

    @Test
    void shouldBindNodeIdInsteadOfInterpolatingItIntoSql() {
        // Given
        GatewayNode node = node("node-1", "Gateway Node 1", "http://127.0.0.1:8081", FIRST_HEARTBEAT);
        this.repository.registerOrRefresh(node);
        GatewayNodePageQuery query =
                new GatewayNodePageQuery("node-1' OR 1 = 1 --", "", Set.of(), new PageRequest(1, 20));

        // When & Then
        assertThat(this.repository.countMatching(query)).isZero();
        assertThat(this.repository.findMatchingPage(query)).isEmpty();
    }

    @Test
    void shouldRejectMissingNodePageQuery() {
        // When & Then
        assertThatThrownBy(() -> this.repository.countMatching(null)).isInstanceOf(NullPointerException.class)
                .hasMessage("query must not be null");
        assertThatThrownBy(() -> this.repository.findMatchingPage(null)).isInstanceOf(NullPointerException.class)
                .hasMessage("query must not be null");
    }

    @Test
    void shouldFindOnlyOnlineNodesInRequestedGroupInStableOrder() {
        // Given
        this.jdbcTemplate.update("""
                INSERT INTO gw_gateway_group
                    (gateway_group_id, group_name, environment, status, revision)
                VALUES
                    ('secondary', 'Secondary Gateway Group', 'test', 'ENABLED', 0)
                """);
        GatewayNode secondNode = node("node-2", "Gateway Node 2", "http://127.0.0.1:8082", SECOND_HEARTBEAT);
        GatewayNode firstNode = node("node-1", "Gateway Node 1", "http://127.0.0.1:8081", FIRST_HEARTBEAT);
        GatewayNode offlineNode = node("node-3", "Gateway Node 3", "http://127.0.0.1:8083", THIRD_HEARTBEAT);
        GatewayNodeRegistration otherGroupRegistration = new GatewayNodeRegistration("node-4", "secondary",
                "Gateway Node 4", URI.create("http://127.0.0.1:8084"));
        GatewayNode otherGroupNode = GatewayNode.registered(otherGroupRegistration, THIRD_HEARTBEAT);
        List.of(secondNode, firstNode, offlineNode, otherGroupNode).forEach(this.repository::registerOrRefresh);
        this.jdbcTemplate.update("UPDATE gw_gateway_node SET status = 'OFFLINE' WHERE node_id = 'node-3'");

        // When
        List<GatewayNode> nodes = this.repository.findOnlineByGatewayGroupId("default");

        // Then
        assertThat(nodes).extracting(node -> node.registration().nodeId()).containsExactly("node-1", "node-2");
        assertThat(nodes).allSatisfy(node -> {
            assertThat(node.registration().gatewayGroupId()).isEqualTo("default");
            assertThat(node.status()).isEqualTo(GatewayNodeStatus.ONLINE);
        });
    }

    @Test
    void shouldReturnEmptyWhenGatewayGroupHasNoOnlineNodes() {
        // When
        List<GatewayNode> nodes = this.repository.findOnlineByGatewayGroupId("default");

        // Then
        assertThat(nodes).isEmpty();
    }

    @Test
    void shouldRejectMissingGatewayGroupIdForOnlineNodeQuery() {
        // When & Then
        assertThatThrownBy(() -> this.repository.findOnlineByGatewayGroupId(null)).isInstanceOf(
                NullPointerException.class).hasMessage("gatewayGroupId must not be null");
    }

    private CompletableFuture<GatewayNodeRegistrationResult> registerAsync(GatewayNode node, ExecutorService executor,
            CountDownLatch ready, CountDownLatch start) {
        return CompletableFuture.supplyAsync(() -> {
            ready.countDown();
            awaitStart(start);
            return this.repository.registerOrRefresh(node);
        }, executor);
    }

    private void awaitStart(CountDownLatch start) {
        try {
            if (!start.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("timed out while waiting to start registration");
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("gateway node registration was interrupted", exception);
        }
    }

    private int nodeCount(String nodeId) {
        return this.jdbcTemplate.queryForObject("SELECT COUNT(*) FROM gw_gateway_node WHERE node_id = ?", Integer.class,
                nodeId);
    }

    private int totalNodeCount() {
        return this.jdbcTemplate.queryForObject("SELECT COUNT(*) FROM gw_gateway_node", Integer.class);
    }

    private Map<String, Object> nodeState(String nodeId) {
        return this.jdbcTemplate.queryForMap("""
                SELECT status, lease_id, last_heartbeat_at, current_config_version
                FROM gw_gateway_node
                WHERE node_id = ?
                """, nodeId);
    }

    private static GatewayNode node(String nodeId, String nodeName, String address, Instant heartbeatAt) {
        GatewayNodeRegistration registration =
                new GatewayNodeRegistration(nodeId, "default", nodeName, URI.create(address));
        return GatewayNode.registered(registration, heartbeatAt);
    }
}
