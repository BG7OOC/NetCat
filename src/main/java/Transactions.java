import java.util.*;
final class Transactions {
 record Pair(Packet request,Packet reply){}
 static String key(Packet p){
  if(p.proto.equals("DNS"))return "DNS "+Insights.flow(p)+" "+p.layers.stream().filter(x->x.startsWith("事务 ID")).findFirst().orElse("").split("   ")[0];
  return "HTTP "+Insights.flow(p);
 }
 static List<Pair> match(List<Packet> rows){
  var requests=new LinkedHashMap<Packet,Packet>();var queues=new HashMap<String,ArrayDeque<Packet>>();
  Set<String> seen=new HashSet<>();
  for(Packet p:rows){
   boolean dns=p.proto.equals("DNS");
   if(!(dns||p.proto.equals("HTTP")))continue;
   boolean request=dns?p.info.startsWith("查询"):p.info.contains("请求");
   boolean response=dns?p.info.startsWith("响应"):p.info.startsWith("HTTP/1.");
   if(!request&&!response)continue;
   String key=key(p);
   if(!dns&&!seen.add(key+" "+p.src+" "+p.a+" "+p.seq))continue;
   var q=queues.computeIfAbsent(key,k->new ArrayDeque<>());
   if(request){requests.put(p,null);q.addLast(p);}
   else if(!q.isEmpty()&&(dns||!p.info.startsWith("HTTP/1.1 1"))){
    Packet a=q.peekFirst();
    if(a.src.equals(p.dst)&&a.a==p.b&&p.ms>=a.ms){requests.put(q.removeFirst(),p);}
   }
  }
  List<Pair> pairs=new ArrayList<>();requests.forEach((k,v)->pairs.add(new Pair(k,v)));return pairs;
 }
 static String describe(Pair pair){
  var p=pair.request();var r=pair.reply();
  return "#"+p.id+"  "+p.proto+"  "+p.info+"   →   "+(r==null?"未见响应":"#"+r.id+"  "+r.info+"   "+(r.ms-p.ms)+" ms");
 }
}
