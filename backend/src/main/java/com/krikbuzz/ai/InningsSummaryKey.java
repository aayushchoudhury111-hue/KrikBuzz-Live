package com.krikbuzz.ai;
import java.io.Serializable; import java.util.Objects;
public class InningsSummaryKey implements Serializable {public String matchId;public int game;public int innings;public InningsSummaryKey(){}public InningsSummaryKey(String m,int g,int i){matchId=m;game=g;innings=i;}@Override public boolean equals(Object o){return o instanceof InningsSummaryKey k&&game==k.game&&innings==k.innings&&Objects.equals(matchId,k.matchId);}@Override public int hashCode(){return Objects.hash(matchId,game,innings);}}
