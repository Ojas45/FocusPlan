package com.focusplan.user;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SiteOwnerTest {

    @Test
    void matchesTheConfiguredEmailHoweverItWasTyped() {
        SiteOwner owner = new SiteOwner(" Ada@Example.com ");
        assertThat(owner.is("ada@example.com")).isTrue();
        assertThat(owner.is("bob@example.com")).isFalse();
        assertThat(owner.is(null)).isFalse();
    }

    @Test
    void isNobodyWhenNotSet() {
        assertThat(new SiteOwner(" ").is("")).isFalse();
        assertThat(new SiteOwner("").is("ada@example.com")).isFalse();
    }
}
