import java.io.*;
import java.util.*;
class HttpTest{
 public static void main(String[] args)throws Exception{
  var p=new ArrayList<Packet>();
  try(var f=new FileInputStream("http-demo.pcap")){Packet.parse(f,p::add);}
  var a=p.getFirst();var b=p.get(1);var c=p.getLast();
  var v=HttpRequestView.read(List.of(a,c,b,b),a);
  assert v.status().startsWith("完整请求")&&v.original().endsWith("2}")&&v.parsed().contains("数学")&&v.parsed().contains("grade  =  8"):v;
  assert HttpRequestView.read(List.of(a,c),a).status().contains("不完整");
  var chunk=HttpRequestView.parse("POST / HTTP/1.1\r\nTransfer-Encoding: chunked\r\nContent-Type: text/plain\r\n\r\n3\r\nabc\r\n0\r\n\r\nGET /next HTTP/1.1\r\n\r\n");
  assert chunk.parsed().endsWith("abc")&&!chunk.original().contains("next");
  var form=HttpRequestView.parse("POST /?token=hidden HTTP/1.1\r\nCookie: hidden\r\nContent-Type: application/x-www-form-urlencoded\r\nContent-Length: 5\r\n\r\na=x+yNEXT");
  assert !form.parsed().contains("hidden")&&form.parsed().contains("x y")&&!form.original().contains("NEXT");
  System.out.println("HTTP OK");
 }
}
