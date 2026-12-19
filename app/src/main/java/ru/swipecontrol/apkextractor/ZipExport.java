package ru.swipecontrol.apkextractor;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.*;

/** Copies only caller-supplied APK paths; output remains local to the selected document. */
public final class ZipExport {
    private ZipExport(){}
    public static final class Result {
        public final int copied,total;
        Result(int copied,int total){this.copied=copied;this.total=total;}
        public boolean complete(){return copied==total && total>0;}
    }
    public static Result write(OutputStream output,List<File> apks,String metadata) throws IOException {
        int copied=0;
        StringBuilder report=new StringBuilder(metadata).append("\n\n=== APK EXPORT ===\n");
        byte[] buffer=new byte[128*1024];
        try(ZipOutputStream zip=new ZipOutputStream(new BufferedOutputStream(output))){
            // APKs are already compressed.
            zip.setLevel(Deflater.NO_COMPRESSION);
            for(int i=0;i<apks.size();i++){
                File apk=apks.get(i);
                String entry=i==0?"base.apk":String.format(Locale.ROOT,"split-%03d-%s",i,safeName(apk.getName()));
                report.append("\n").append(entry).append(" | source: ").append(apk.getName()).append("\n");
                if(!apk.isFile() || !apk.canRead()){
                    report.append("SKIPPED: APK inaccessible\n");continue;
                }
                MessageDigest digest;
                try{digest=MessageDigest.getInstance("SHA-256");}catch(Exception e){throw new IOException(e);}
                long size=0,expected=apk.length();
                InputStream source;
                try{source=new BufferedInputStream(new FileInputStream(apk));}
                catch(IOException ex){report.append("SKIPPED: ").append(ex.getClass().getSimpleName()).append("\n");continue;}
                boolean failed=false;
                try(InputStream in=source){
                    zip.putNextEntry(new ZipEntry(entry));
                    try{
                        while(true){
                            int n;
                            try{n=in.read(buffer);}
                            catch(IOException ex){failed=true;report.append("PARTIAL: read failed\n");break;}
                            if(n<0)break;
                            zip.write(buffer,0,n);digest.update(buffer,0,n);size+=n;
                        }
                    }finally{zip.closeEntry();}
                }
                if(!failed && size==expected && size>0){
                    copied++;report.append("OK "); 
                }else{report.append("PARTIAL / INCOMPLETE ");}
                report.append(size).append(" / ").append(expected).append(" bytes; SHA256=").append(hex(digest.digest())).append("\n");
            }
            report.append("\nRESULT: ").append(copied).append(" / ").append(apks.size()).append(" complete APK files\n");
            zip.putNextEntry(new ZipEntry("report.txt"));
            zip.write(report.toString().getBytes(StandardCharsets.UTF_8));zip.closeEntry();
        }
        return new Result(copied,apks.size());
    }
    private static String safeName(String name){
        String cleaned=name.replaceAll("[^A-Za-z0-9._-]","_");
        return cleaned.length()>100?cleaned.substring(cleaned.length()-100):cleaned;
    }
    public static String hex(byte[] bytes){
        StringBuilder s=new StringBuilder();for(byte b:bytes)s.append(String.format(Locale.ROOT,"%02x",b&255));return s.toString();
    }
}
