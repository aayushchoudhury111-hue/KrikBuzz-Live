package com.krikbuzz.match;
import com.krikbuzz.auth.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration public class MatchSeed {
 @Bean ApplicationRunner seed(MatchRepository matches,MatchStateRepository states,UserRepository users,PasswordEncoder passwords,@Value("${app.admin-email}")String email,@Value("${app.admin-password}")String password){return args->{
  if(!matches.existsById("demo"))try{var demo=new MatchEntity("demo","Krikbuzz Live","Mumbai Meteors","Delhi Dynamos","LIVE");demo.venueName="Meteors Cricket Ground, Mumbai";demo.stadiumType="Open-air cricket ground";demo.venueCity="Mumbai";demo.teamACaptain="A. Rao";demo.teamBCaptain="N. Shah";demo.teamAWicketkeeper="V. Iyer";demo.teamBWicketkeeper="K. Patel";matches.save(demo);}catch(DataIntegrityViolationException ignored){}
  if(!states.existsById("demo"))try{states.save(new MatchState("demo"));}catch(DataIntegrityViolationException ignored){}
  String normalized=email.toLowerCase(java.util.Locale.ROOT);if(users.findByEmail(normalized).isEmpty())try{users.save(new UserEntity(normalized,"Administrator",passwords.encode(password),"ADMIN"));}catch(DataIntegrityViolationException ignored){}
 };}
}

