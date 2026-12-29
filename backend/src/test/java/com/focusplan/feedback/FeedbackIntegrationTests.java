package com.focusplan.feedback;

import static org.assertj.core.api.Assertions.assertThat;

import com.focusplan.feedback.FeedbackService.FeedbackView;
import com.focusplan.feedback.FeedbackService.Kind;
import com.focusplan.support.IntegrationTest;
import com.focusplan.user.SiteOwner;
import com.focusplan.user.UserResponse;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.mockito.Mockito.when;

class FeedbackIntegrationTests extends IntegrationTest {

    private static final String URI = "/api/v1/feedback";

    @MockitoBean SiteOwner siteOwner;
    @Autowired JdbcClient jdbc;

    private TestUser owner;
    private TestUser sender;

    @BeforeEach
    void people() {
        owner = newUser();
        sender = newUser();
        when(siteOwner.is(owner.email())).thenReturn(true);
    }

    private List<FeedbackView> inboxFrom(TestUser user) {
        return get(owner, URI).expectStatus().isOk()
                .expectBody(new ParameterizedTypeReference<List<FeedbackView>>() {}).returnResult().getResponseBody()
                .stream().filter(f -> f.email().equals(user.email())).toList();
    }

    @Test
    void theOwnerReadsWhatPeopleSendNewestFirst() {
        post(sender, URI, Map.of("kind", "PROBLEM", "message", "  The timer jumped  ", "page", "/focus"))
                .expectStatus().isNoContent();
        post(sender, URI, Map.of("kind", "IDEA", "message", "A widget")).expectStatus().isNoContent();

        assertThat(inboxFrom(sender)).extracting(FeedbackView::message).containsExactly("A widget", "The timer jumped");
        assertThat(inboxFrom(sender).getLast()).satisfies(f -> {
            assertThat(f.kind()).isEqualTo(Kind.PROBLEM);
            assertThat(f.page()).isEqualTo("/focus");
        });
    }

    @Test
    void nobodyElseCanReadIt() {
        get(sender, URI).expectStatus().isNotFound();
        rest.get().uri(URI).exchange().expectStatus().isUnauthorized();
        assertThat(me(sender).owner()).isFalse();
        assertThat(me(owner).owner()).isTrue();
    }

    @Test
    void rejectsEmptyTooLongAndPrivateAddresses() {
        post(sender, URI, Map.of("kind", "IDEA", "message", "  ")).expectStatus().isBadRequest();
        post(sender, URI, Map.of("kind", "IDEA", "message", "x".repeat(2001))).expectStatus().isBadRequest();
        post(sender, URI, Map.of("message", "No kind")).expectStatus().isBadRequest();
        post(sender, URI, Map.of("kind", "IDEA", "message", "Hi", "page", "/rooms/join/ABCD-EFGH"))
                .expectStatus().isBadRequest();
        assertThat(inboxFrom(sender)).isEmpty();
    }

    @Test
    void goesWhenTheAccountDoes() {
        post(sender, URI, Map.of("kind", "OTHER", "message", "Bye")).expectStatus().isNoContent();
        jdbc.sql("DELETE FROM users WHERE id = :id").param("id", sender.id()).update();
        assertThat(jdbc.sql("SELECT count(*) FROM feedback WHERE user_id = :id").param("id", sender.id())
                .query(Integer.class).single()).isZero();
    }

    private UserResponse me(TestUser user) {
        return get(user, "/api/v1/users/me").expectBody(UserResponse.class).returnResult().getResponseBody();
    }
}
