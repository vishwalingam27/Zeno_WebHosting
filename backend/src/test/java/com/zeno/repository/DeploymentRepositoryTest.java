package com.zeno.repository;

import com.zeno.entity.Deployment;
import com.zeno.entity.DeploymentStatus;
import com.zeno.entity.User;
import com.zeno.entity.UserRole;
import com.zeno.entity.Website;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@ActiveProfiles("test")
class DeploymentRepositoryTest {

    @Autowired
    private DeploymentRepository deploymentRepository;

    @Autowired
    private WebsiteRepository websiteRepository;

    @Autowired
    private UserRepository userRepository;

    private Website persistWebsite(String username, String slug) {
        User user = userRepository.saveAndFlush(
                new User(username, "User " + username, username + "@example.com", "hash", UserRole.USER));
        return websiteRepository.saveAndFlush(
                new Website(user, "Site " + username, slug, null, DeploymentStatus.UPLOADING));
    }

    private Deployment persistDeployment(Website website, int version, DeploymentStatus status) {
        Deployment deployment = new Deployment(website, version);
        deployment.setStatus(status);
        return deploymentRepository.saveAndFlush(deployment);
    }

    @Test
    void newDeploymentStartsAsUploadingWithZeroCounters() {
        Website website = persistWebsite("alice", "portfolio");

        Deployment deployment = deploymentRepository.saveAndFlush(new Deployment(website, 1));

        assertThat(deployment.getId()).isNotNull();
        assertThat(deployment.getStatus()).isEqualTo(DeploymentStatus.UPLOADING);
        assertThat(deployment.getFileCount()).isZero();
        assertThat(deployment.getTotalSize()).isZero();
        assertThat(deployment.getUploadedAt()).isNotNull();
        assertThat(deployment.getCreatedAt()).isNotNull();
        assertThat(deployment.getDeployedAt()).isNull();
        assertThat(deployment.getErrorMessage()).isNull();
    }

    @Test
    void nextVersionStartsAtZeroAndIsCountedPerWebsite() {
        Website alice = persistWebsite("alice", "portfolio");
        Website bob = persistWebsite("bob", "portfolio");

        assertThat(deploymentRepository.findMaxVersionByWebsiteId(alice.getId())).isZero();

        persistDeployment(alice, 1, DeploymentStatus.PUBLISHED);
        persistDeployment(alice, 2, DeploymentStatus.PUBLISHED);
        persistDeployment(bob, 1, DeploymentStatus.PUBLISHED);

        assertThat(deploymentRepository.findMaxVersionByWebsiteId(alice.getId())).isEqualTo(2);
        assertThat(deploymentRepository.findMaxVersionByWebsiteId(bob.getId())).isEqualTo(1);
    }

    @Test
    void rejectsDuplicateVersionForTheSameWebsite() {
        Website website = persistWebsite("alice", "portfolio");
        persistDeployment(website, 1, DeploymentStatus.PUBLISHED);

        assertThatThrownBy(() -> persistDeployment(website, 1, DeploymentStatus.FAILED))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void returnsHistoryNewestFirstAndResolvesLatestDeployment() {
        Website website = persistWebsite("alice", "portfolio");
        persistDeployment(website, 1, DeploymentStatus.FAILED);
        persistDeployment(website, 2, DeploymentStatus.PUBLISHED);
        persistDeployment(website, 3, DeploymentStatus.PUBLISHED);

        List<Deployment> history = deploymentRepository.findByWebsiteIdOrderByDeploymentVersionDesc(website.getId());

        assertThat(history).extracting(Deployment::getDeploymentVersion).containsExactly(3, 2, 1);
        assertThat(deploymentRepository.findFirstByWebsiteIdOrderByDeploymentVersionDesc(website.getId()))
                .isPresent()
                .get()
                .extracting(Deployment::getDeploymentVersion)
                .isEqualTo(3);
    }

    @Test
    void deploymentLookupIsScopedToItsWebsite() {
        Website alice = persistWebsite("alice", "portfolio");
        Website bob = persistWebsite("bob", "shop");
        Deployment aliceDeployment = persistDeployment(alice, 1, DeploymentStatus.PUBLISHED);

        assertThat(deploymentRepository.findByIdAndWebsiteId(aliceDeployment.getId(), alice.getId())).isPresent();
        assertThat(deploymentRepository.findByIdAndWebsiteId(aliceDeployment.getId(), bob.getId())).isEmpty();
    }

    @Test
    void recentActivityIsScopedToOwnerAndNewestFirst() {
        Website alice = persistWebsite("alice", "portfolio");
        Website bob = persistWebsite("bob", "shop");
        Deployment first = persistDeployment(alice, 1, DeploymentStatus.PUBLISHED);
        Deployment second = persistDeployment(alice, 2, DeploymentStatus.FAILED);
        Deployment bobDeployment = persistDeployment(bob, 1, DeploymentStatus.PUBLISHED);

        List<Deployment> recent =
                deploymentRepository.findRecentByOwner(alice.getUser().getId(), PageRequest.of(0, 10));

        assertThat(recent).extracting(Deployment::getId).containsExactly(second.getId(), first.getId());
        assertThat(recent).noneMatch(d -> d.getId().equals(bobDeployment.getId()));
        assertThat(recent).allSatisfy(d ->
                assertThat(d.getWebsite().getUser().getId()).isEqualTo(alice.getUser().getId()));
    }

    @Test
    void countsDeploymentsPerOwnerAndStatus() {
        Website alice = persistWebsite("alice", "portfolio");
        Website bob = persistWebsite("bob", "shop");
        persistDeployment(alice, 1, DeploymentStatus.PUBLISHED);
        persistDeployment(alice, 2, DeploymentStatus.FAILED);
        persistDeployment(alice, 3, DeploymentStatus.PUBLISHED);
        persistDeployment(bob, 1, DeploymentStatus.FAILED);

        assertThat(deploymentRepository.countByWebsiteUserIdAndStatus(alice.getUser().getId(), DeploymentStatus.FAILED))
                .isEqualTo(1);
        assertThat(deploymentRepository.countByWebsiteUserIdAndStatus(alice.getUser().getId(), DeploymentStatus.PUBLISHED))
                .isEqualTo(2);
        assertThat(deploymentRepository.countByWebsiteUserIdAndStatus(bob.getUser().getId(), DeploymentStatus.FAILED))
                .isEqualTo(1);
    }

    @Test
    void findsNonTerminalDeploymentsForStartupRecovery() {
        Website website = persistWebsite("alice", "portfolio");
        persistDeployment(website, 1, DeploymentStatus.PUBLISHED);
        persistDeployment(website, 2, DeploymentStatus.VALIDATING);
        persistDeployment(website, 3, DeploymentStatus.FAILED);
        persistDeployment(website, 4, DeploymentStatus.DEPLOYING);

        List<Deployment> unfinished = deploymentRepository.findByStatusIn(List.of(
                DeploymentStatus.UPLOADING,
                DeploymentStatus.VALIDATING,
                DeploymentStatus.EXTRACTING,
                DeploymentStatus.DEPLOYING));

        assertThat(unfinished).extracting(Deployment::getDeploymentVersion).containsExactlyInAnyOrder(2, 4);
    }

    @Test
    void bulkDeletesAllDeploymentsOfOneWebsiteOnly() {
        Website alice = persistWebsite("alice", "portfolio");
        Website bob = persistWebsite("bob", "shop");
        persistDeployment(alice, 1, DeploymentStatus.PUBLISHED);
        persistDeployment(alice, 2, DeploymentStatus.FAILED);
        Deployment bobDeployment = persistDeployment(bob, 1, DeploymentStatus.PUBLISHED);

        int deleted = deploymentRepository.deleteAllByWebsiteId(alice.getId());

        assertThat(deleted).isEqualTo(2);
        assertThat(deploymentRepository.findByWebsiteIdOrderByDeploymentVersionDesc(alice.getId())).isEmpty();
        assertThat(deploymentRepository.findById(bobDeployment.getId())).isPresent();
    }
}
