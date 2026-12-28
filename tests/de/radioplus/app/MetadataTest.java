package de.radioplus.app;
import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.util.Arrays;
import java.nio.charset.StandardCharsets;

public class MetadataTest {
    public static void main(String[] args) throws Exception {
        HttpServer server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/metadata",exchange->{
            if(!"1".equals(exchange.getRequestHeaders().getFirst("Icy-MetaData")))throw new AssertionError("Missing ICY header");
            byte[] metadata="StreamTitle='Example Artist – Example Title';".getBytes(StandardCharsets.UTF_8);
            int size=(metadata.length+15)/16;
            byte[] payload=new byte[32+1+size*16];
            payload[32]=(byte)size;
            System.arraycopy(metadata,0,payload,33,metadata.length);
            exchange.getResponseHeaders().set("icy-metaint","32");
            exchange.sendResponseHeaders(200,payload.length);
            exchange.getResponseBody().write(payload);exchange.close();
        });
        server.createContext("/nometa",exchange->{exchange.sendResponseHeaders(200,-1);exchange.close();});
        server.start();
        try{
            String prefix="http://127.0.0.1:"+server.getAddress().getPort();
            if(!"Example Artist – Example Title".equals(RadioDirectory.currentTitle(prefix+"/metadata")))throw new AssertionError("Metadata parser");
            if(!"".equals(RadioDirectory.currentTitle(prefix+"/nometa")))throw new AssertionError("Absent metadata");
            if(!Station.isStream("https://example.org/radio")||Station.isStream("file:///data/local.txt")||Station.isStream("https://user:password@example.org"))throw new AssertionError("URL validation");
            System.out.println("PASS: ICY metadata, absent metadata, URL validation");
        }finally{server.stop(0);}
    }
}
