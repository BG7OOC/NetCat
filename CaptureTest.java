import com.sun.jna.*;
import java.util.*;
import java.io.*;
class CaptureTest {
 public static void main(String[] args)throws Exception{
  var calls=new ArrayList<String>();
  Capture.Winsock api=(Capture.Winsock)java.lang.reflect.Proxy.newProxyInstance(CaptureTest.class.getClassLoader(),new Class[]{Capture.Winsock.class},(proxy,m,a)->{
   calls.add(m.getName());
   switch(m.getName()){
    case "socket":return 123L;
    case "recv":
     Pointer p=(Pointer)a[1];p.clear(20);p.setByte(0,(byte)69);p.setByte(9,(byte)99);
     int n=Collections.frequency(calls,"recv");
     if(n>3)throw new AssertionError();
     if(n>1)p.write(n==2?12:16,new byte[]{(byte)192,0,2,1},0,4);
     return 20;
   }
   return 0;
  });
  var rows=new ArrayList<Packet>();
  new Capture(api).read("192.0.2.1",()->rows.size()==2,rows::add);
  assert Collections.frequency(calls,"recv")==3;
  assert calls.getLast().equals("WSACleanup")&&calls.contains("closesocket");
  assert rows.getFirst().src.equals("192.0.2.1")&&rows.getLast().dst.equals("192.0.2.1");
  var buf=new ByteArrayOutputStream();WriterNG.write(buf,rows);
  var copy=new ArrayList<Packet>();Packet.parse(new ByteArrayInputStream(buf.toByteArray()),copy::add);
  assert copy.size()==2&&copy.getFirst().link==101;
  System.out.println("Local IPv4 mock OK");
 }
}
