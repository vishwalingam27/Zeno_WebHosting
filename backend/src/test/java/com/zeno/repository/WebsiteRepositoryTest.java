package com.zeno.repository;

import com.zeno.entity.DeploymentStatus;
import com.zeno.entity.User;
import com.zeno.entity.UserRole;
import com.zeno.entity.Website;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@ActiveProfiles("test")
class WebsiteRepositoryTest {

    @Autowired
    private WebsiteRepository websiteRepository;

    @Autowired
    private UserRepository userRepository;

    private User persistUser(String username) {
        return userRepository.saveAndFlush(
                new User(username, "User " + username, username + "@example.com", "hash", UserRole.USER));
    }

    private Website persistWebsite(User owner, String name, String slug, DeploymentStatus status) {
        return websiteRepository.saveAndFlush(new Website(owner, name, slug, "Description", status));
    }

    @Test
    void savesWebsiteWithOwnerAndDefaults() {
        User owner = persistUser("jane");

        Website website = websiteRepository.saveAndFlush(
                new Website(owner, "Portfolio", "portfolio", null, null));

        assertThat(website.getId()).isNotNull();
        assertThat(website.getDeploymentStatus()).isEqualTo(DeploymentStatus.UPLOADING);
        assertThat(website.getCreatedAt()).isNotNull();
        assertThat(website.getUpdatedAt()).isNotNull();
        assertThat(website.getUser().getId()).isEqualTo(owner.getId());
        assertThat(website.getStoragePath()).isNull();
        assertThat(website.getEntryFile()).isNull();
    }

    @Test
    void ownerScopedLookupHidesOtherUsersWebsites() {
        User alice = persistUser("alice");
        User bob = persistUser("bob");
        Website aliceSite = persistWebsite(alice, "Alice Portfolio", "portfolio", DeploymentStatus.PUBLISHED);

        assertThat(websiteRepository.findByIdAndUserId(aliceSite.getId(), alice.getId())).isPresent();
        // Bob knows Alice's website id, but the owner-scoped query returns nothing.
        assertThat(websiteRepository.findByIdAndUserId(aliceSite.getId(), bob.getId())).isEmpty();
        assertThat(websiteRepository.findByIdAndUserId(999_999L, alice.getId())).isEmpty();
    }

    @Test
    void sameSlugIsAllowedForDifferentUsersButNotWithinOneAccount() {
        User alice = persistUser("alice");
        User bob = persistUser("bob");

        persistWebsite(alice, "Alice Portfolio", "portfolio", null);
        assertThat(websiteRepository.existsByUserIdAndProjectSlug(alice.getId(), "portfolio")).isTrue();
        assertThat(websiteRepository.findByUserIdAndProjectSlug(alice.getId(), "portfolio")).isPresent();

        // URLs are namespaced by username, so Bob may use the same slug.
        persistWebsite(bob, "Bob Portfolio", "portfolio", null);
        assertThat(websiteRepository.existsByUserIdAndProjectSlug(bob.getId(), "portfolio")).isTrue();

        assertThatThrownBy(() -> persistWebsite(alice, "Second Site", "portfolio", null))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void findsWebsiteByUsernameAndSlugForPublicHosting() {
        User alice = persistUser("alice");
        persistWebsite(alice, "Alice Portfolio", "portfolio", DeploymentStatus.PUBLISHED);

        Optional<Website> found = websiteRepository.findByUser_UsernameAndProjectSlug("alice", "portfolio");

        assertThat(found).isPresent();
        assertThat(found.get().getUser().getUsername()).isEqualTo("alice");
        assertThat(websiteRepository.findByUser_UsernameAndProjectSlug("alice", "missing")).isEmpty();
        assertThat(websiteRepository.findByUser_UsernameAndProjectSlug("bob", "portfolio")).isEmpty();
    }

    @Test
    void countsWebsitesPerOwnerAndStatus() {
        User alice = persistUser("alice");
        User bob = persistUser("bob");
        persistWebsite(alice, "One", "one", DeploymentStatus.PUBLISHED);
        persistWebsite(alice, "Two", "two", DeploymentStatus.FAILED);
        persistWebsite(alice, "Three", "three", DeploymentStatus.PUBLISHED);
        persistWebsite(bob, "Bob One", "bob-one", DeploymentStatus.PUBLISHED);

        assertThat(websiteRepository.countByUserId(alice.getId())).isEqualTo(3);
        assertThat(websiteRepository.countByUserIdAndDeploymentStatus(alice.getId(), DeploymentStatus.PUBLISHED))
                .isEqualTo(2);
        assertThat(websiteRepository.countByUserIdAndDeploymentStatus(alice.getId(), DeploymentStatus.FAILED))
                .isEqualTo(1);
        assertThat(websiteRepository.countByUserIdAndDeploymentStatus(bob.getId(), DeploymentStatus.FAILED))
                .isZero();
        assertThat(websiteRepository.countByUserId(999_999L)).isZero();
    }
}
