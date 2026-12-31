from struct import pack
def frame(i):
 rev=i in (1,3,4)
 if i<2:
  d=pack('!6H',99,0x8183 if rev else 256,1,0,0,0)+b'\x07example\x03org\0\0\1\0\1'
  payload=pack('!4H',53 if rev else 50100,50100 if rev else 53,len(d)+8,0)+d
 else:
  payload=pack('!HHIIBBHHH',80 if rev else 50101,50101 if rev else 80,1,1,80,4 if i==4 else 24,65535,0,0)+[b'GET / HTTP/1.1\r\nHost: example.org\r\n\r\n',b'HTTP/1.1 404 Not Found\r\n\r\n',b''][i-2]
 return bytes.fromhex('0200000000010200000000020800')+pack('!BBHHHBBHII',69,0,20+len(payload),i,0,64,17 if i<2 else 6,0,0xc0000202 if rev else 0xc0000201,0xc0000201 if rev else 0xc0000202)+payload
def block(t,x):
 return pack('<II',t,len(x)+12)+x+pack('<I',len(x)+12)
pc=pack('<IHHIIII',0xa1b2c3d4,2,4,0,0,65535,1)
ng=block(0xa0d0d0a,pack('<IHHq',0x1a2b3c4d,1,0,-1))+block(1,pack('<HHI',1,0,65535))
for i in range(5):
 x=frame(i);n=len(x);t=1700000000000000+i*42000
 pc+=pack('<IIII',t//1000000,t%1000000,n,n)+x
 ng+=block(6,pack('<IIIII',0,t>>32,t&0xffffffff,n,n)+x+bytes(-n%4))
open('demo.pcap','wb').write(pc);open('demo.pcapng','wb').write(ng)
body='{"subject":"数学","page":2}'.encode()
req=b'POST /api/study?mode=review&grade=8 HTTP/1.1\r\nHost: example.org\r\nContent-Type: application/json\r\nContent-Length: '+str(len(body)).encode()+b'\r\n\r\n'+body
sample=pc[:24]
for idx,(a,b) in enumerate([(0,57),(57,len(req)-9),(len(req)-9,len(req))]):
 data=bytearray(frame(2)[:54])+req[a:b]
 data[16:18]=pack('!H',len(data)-14)
 data[38:42]=pack('!I',100+a)
 sample+=pack('<IIII',1700000000,idx*10000,len(data),len(data))+data
open('http-demo.pcap','wb').write(sample)
