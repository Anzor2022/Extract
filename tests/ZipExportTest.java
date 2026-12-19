import ru.swipecontrol.apkextractor.ZipExport;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
public class ZipExportTest {
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory(Paths.get("."),"apk-test-");
        try{
            File base=root.resolve("base.apk").toFile(), split=root.resolve("split_x.apk").toFile();
            Files.write(base.toPath(),new byte[]{1,2,3});
            Files.write(split.toPath(),new byte[]{4,5});
            ByteArrayOutputStream data=new ByteArrayOutputStream();
            ZipExport.Result r=ZipExport.write(data,Arrays.asList(base,split,root.resolve("absent.apk").toFile()),"test metadata");
            if(r.complete()||r.copied!=2||r.total!=3)throw new AssertionError("partial result");
            Map<String,byte[]> entries=new HashMap<>();
            try(ZipInputStream zip=new ZipInputStream(new ByteArrayInputStream(data.toByteArray()))){
                ZipEntry e;while((e=zip.getNextEntry())!=null)entries.put(e.getName(),zip.readAllBytes());
            }
            if(!Arrays.equals(entries.get("base.apk"),new byte[]{1,2,3}))throw new AssertionError("base");
            if(!Arrays.equals(entries.get("split-001-split_x.apk"),new byte[]{4,5}))throw new AssertionError("split");
            String report=new String(entries.get("report.txt"),java.nio.charset.StandardCharsets.UTF_8);
            if(!report.contains("SKIPPED")||!report.contains("2 / 3")||!report.contains("039058c6f2c0cb492c533b0a4d14ef77cc0f78abccced5287d84a1a2011cfb81"))throw new AssertionError(report);
            ByteArrayOutputStream full=new ByteArrayOutputStream();
            if(!ZipExport.write(full,Arrays.asList(base,split),"test").complete())throw new AssertionError("full");
            System.out.println("PASS: base, split, report, SHA256, inaccessible APK, completion status");
        }finally{
            try(java.util.stream.Stream<Path> paths=Files.walk(root)){paths.sorted(Comparator.reverseOrder()).forEach(p->{try{Files.delete(p);}catch(IOException ignored){}});}
        }
    }
}
