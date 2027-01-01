import java.util.*;
class UnixTest {
 public static void main(String[] args)throws Exception{
  assert UnixCapture.linkType(12)==101&&UnixCapture.linkType(1)==1&&UnixCapture.linkType(999)==-1;
  var rows=UnixOwners.parse("p123\nPTCP\nn127.0.0.1:12345->192.0.2.1:443\np456\nPUDP\nn[2001:db8::1]:5353\n");
  assert rows.size()==2&&rows.get(0).peer()==443&&rows.get(1).local().equals("2001:db8::1");
  assert UnixOwners.endpoint("*:53").port()==53;
  assert UnixOwners.parse("p1\nPTCP\nn*:80\n").isEmpty();
  System.out.println("Unix adapter tests OK");
 }
}
