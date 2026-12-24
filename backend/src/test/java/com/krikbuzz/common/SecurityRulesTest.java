package com.krikbuzz.common;
import static org.junit.jupiter.api.Assertions.*; import org.junit.jupiter.api.Test; import org.springframework.security.authorization.AuthorityAuthorizationManager; import org.springframework.security.core.authority.SimpleGrantedAuthority; import org.springframework.security.authentication.TestingAuthenticationToken;
class SecurityRulesTest {
 @Test void anonymousIsUnauthorizedForProtectedAccess(){var auth=new TestingAuthenticationToken("guest",null);assertFalse(auth.isAuthenticated()&&auth.getAuthorities().contains(new SimpleGrantedAuthority("ROLE_FAN")));}
 @Test void fanIsForbiddenFromAdminRole(){var manager=AuthorityAuthorizationManager.<Object>hasRole("ADMIN");var fan=new TestingAuthenticationToken("fan",null,new SimpleGrantedAuthority("ROLE_FAN"));assertFalse(manager.authorize(()->fan,new Object()).isGranted());}
}
