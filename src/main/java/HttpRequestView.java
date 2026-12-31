import java.io.*;
import java.util.*;
import java.net.URLDecoder;
import static java.nio.charset.StandardCharsets.*;

record HttpRequestView(String status,String parsed,String original){
 static final int LIMIT=1048576;
 static HttpRequestView notice(String s){return new HttpRequestView(s,s,"");}
 static HttpRequestView read(List<Packet> rows,Packet first){
  if(first.offset<0||first.end<=first.offset)return notice("请选择带数据的 TCP 请求起始包。");
  int type=first.u(first.offset);
  if((type>=20&&type<=23&&first.end-first.offset>=3&&first.u(first.offset+1)==3))
   return notice("TLS 加密记录，无法直接读取 HTTPS 请求。");
  List<Packet> parts=new ArrayList<>();
  for(Packet p:rows){
   if(p.id<first.id||p.offset<0||p.a!=first.a||p.b!=first.b||!p.src.equals(first.src)||!p.dst.equals(first.dst))continue;
   if(p!=first&&(p.tcpFlags&2)!=0)break;
   int pos=p.seq-first.seq;
   if(pos>=0&&pos<LIMIT&&p.end>p.offset)parts.add(p);
   if((p.tcpFlags&5)!=0)break;
  }
  parts.sort(Comparator.comparingInt(p->p.seq-first.seq));
  var out=new ByteArrayOutputStream();
  for(Packet p:parts){
   int pos=p.seq-first.seq;
   if(pos>out.size())break;
   int start=p.offset+out.size()-pos;
   if(start<p.end)out.write(p.data,start,Math.min(LIMIT-out.size(),p.end-start));
   if(out.size()==LIMIT)break;
  }
  return parse(out.toString(ISO_8859_1));
 }
 static String text(String bytes){return new String(bytes.getBytes(ISO_8859_1),UTF_8);}
 static String decode(String v){try{return URLDecoder.decode(v,UTF_8);}catch(IllegalArgumentException e){return v;}}
 static boolean secret(String k){return k.toLowerCase(Locale.ROOT).matches(".*(authorization|cookie|password|passwd|token|secret|session|api[-_]?key|credential|signature|auth|pwd).*");}
 static String params(String s){
  StringBuilder out=new StringBuilder();
  for(String pair:s.split("&",501)){
   String[] kv=pair.split("=",2);String k=decode(kv[0]);
   out.append(k).append("  =  ").append(secret(k)?"••••":kv.length==2?decode(kv[1]):"").append('\n');
   if(out.length()>65536){out.append("参数预览已截断");break;}
  }return out.toString();
 }
 static String pretty(String s){
  StringBuilder b=new StringBuilder();boolean quote=false,escape=false;int depth=0;
  for(char c:s.toCharArray()){
   if(b.length()>LIMIT||depth>64)return s;
   if(quote){b.append(c);if(escape)escape=false;else if(c=='\\')escape=true;else if(c=='"')quote=false;continue;}
   if(c=='"'){quote=true;b.append(c);}
   else if(c=='{'||c=='[')b.append(c).append('\n').append("  ".repeat(++depth));
   else if(c=='}'||c==']')b.append('\n').append("  ".repeat(depth=Math.max(0,depth-1))).append(c);
   else if(c==',')b.append(",\n").append("  ".repeat(depth));
   else if(c==':')b.append(": ");
   else if(!Character.isWhitespace(c))b.append(c);
  }return b.toString();
 }
 static HttpRequestView parse(String s){
  if(!s.startsWith("GET ")&&!s.startsWith("POST ")&&!s.startsWith("PUT ")&&!s.startsWith("PATCH ")&&!s.startsWith("DELETE ")&&!s.startsWith("HEAD ")&&!s.startsWith("OPTIONS ")&&!s.startsWith("CONNECT ")&&!s.startsWith("TRACE "))
   return notice("未找到明文 HTTP/1.x 请求行。请选中请求起始包，HTTPS 密文不能直接解析。");
  int split=s.indexOf("\r\n\r\n");
  if(split<0)return new HttpRequestView("请求头不完整","缺少请求头结束标记，可能缺包或超出 1 MiB。",text(s));
  if(split>65536)return notice("请求头超过 64 KiB。");
  String[] lines=text(s.substring(0,split)).split("\r\n");
  String[] line=lines[0].split(" ",3);
  if(line.length!=3||!line[2].matches("HTTP/1[.][01]"))return notice("无法识别 HTTP/1.x 请求行。");
  String[] target=line[1].split("[?]",2);
  var head=new StringBuilder();Map<String,String> headers=new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
  for(int i=1;i<lines.length;i++){
   int colon=lines[i].indexOf(':');if(colon<=0)return notice("请求头格式异常。");
   String k=lines[i].substring(0,colon).trim(),v=lines[i].substring(colon+1).trim();
   if(headers.put(k,v)!=null&&(k.equalsIgnoreCase("Content-Length")||k.equalsIgnoreCase("Transfer-Encoding")))return notice("消息长度字段重复，无法确定边界。");
   head.append(k).append(": ").append(secret(k)?"••••":v).append('\n');
  }
  int pos=split+4,finish=pos;boolean complete=true;
  String body="",te=headers.getOrDefault("Transfer-Encoding","");
  try{
   if(!te.isEmpty()){
    if(!te.equalsIgnoreCase("chunked")||headers.containsKey("Content-Length"))return notice("传输编码不支持或长度字段冲突。");
    StringBuilder chunks=new StringBuilder();complete=false;
    while(pos<s.length()){
     int e=s.indexOf("\r\n",pos);if(e<0)break;
     int n=Integer.parseInt(s.substring(pos,e).split(";",2)[0].trim(),16);pos=e+2;
     if(n<0)throw new NumberFormatException();
     if(n==0){int end=s.indexOf("\r\n\r\n",pos-2);if(end>=0){complete=true;finish=end+4;}break;}
     if(n>s.length()-pos-2)break;
     chunks.append(s,pos,pos+n);pos+=n;
     if(!s.startsWith("\r\n",pos))return notice("分块结束标记异常。");
     pos+=2;
    }
    body=chunks.toString();if(!complete)finish=s.length();
   }else{
    long n=Long.parseLong(headers.getOrDefault("Content-Length","0"));
    if(n<0)throw new NumberFormatException();
    complete=n<=s.length()-pos;finish=complete?pos+(int)n:s.length();body=s.substring(pos,finish);
   }
  }catch(NumberFormatException e){return notice("正文长度字段无效。");}
  String mime=headers.getOrDefault("Content-Type","").toLowerCase(Locale.ROOT);
  String status=(complete?"完整请求":"请求不完整 · 缺包、采集中或超过 1 MiB")+"   ·   "+finish+" B";
  String value=text(body);
  if(!body.isEmpty()){
   if(headers.containsKey("Content-Encoding")||value.indexOf(0)>=0)value="编码或二进制正文，请查看原始字节。";
   else if(mime.contains("x-www-form-urlencoded"))value=params(value);
   else if(mime.contains("json"))value=value.toLowerCase(Locale.ROOT).matches("(?s).*(password|token|secret|api.key|authorization|cookie|session|pwd).*")?"检测到可能的敏感字段，正文已折叠。":pretty(value);
   else if(!mime.startsWith("text/"))value="未识别的正文类型，请查看原文。";
  }
  String desc="方法    "+line[0]+"     版本    "+line[2]+"\n主机    "+headers.getOrDefault("Host","—")+"\n路径    "+target[0]+
   (target.length>1?"\n\n查询参数\n"+params(target[1]):"")+"\n\n请求头\n"+head+"\n正文   "+body.length()+" B\n"+(body.isEmpty()?"（空）":value);
  return new HttpRequestView(status,desc,text(s.substring(0,finish)));
 }
}
