import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import static org.junit.jupiter.api.Assertions.*;

public class AuditTest {
    static final HttpClient client = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(3)).build();
    static HttpResponse<String> request(String path, String body) throws Exception {
        var req = HttpRequest.newBuilder(URI.create("http://127.0.0.1:18781/"+path))
            .timeout(Duration.ofSeconds(5));
        if(body!=null) req.POST(HttpRequest.BodyPublishers.ofString(body));
        return client.send(req.build(),HttpResponse.BodyHandlers.ofString());
    }
    static String note(){ return "notes/"+UUID.randomUUID()+"/"; }

    @ParameterizedTest
    @CsvSource({"福利,v1,pending","福利,v2,approved","免费领取,v1,approved",
                "免费领取,v2,pending","返利,v2,pending","周末,v2,approved"})
    void contract(String text,String version,String state) throws Exception {
        var result=request("scan/"+version,text);
        assertEquals(200,result.statusCode());
        assertEquals(state,result.headers().firstValue("X-State").orElseThrow());
        assertTrue(result.body().contains("\"state\":\""+state+"\""));
    }
    @Test void overlappingRules() throws Exception {
        var json=request("scan/v2","🌸高额返利返利").body();
        assertTrue(json.contains("\"byte\":4,\"rule\":\"高额返利\""));
        assertTrue(json.contains("\"byte\":10,\"rule\":\"返利\""));
        assertTrue(json.contains("\"byte\":16,\"rule\":\"返利\""));
    }
    @Test void emptyBody() throws Exception {
        assertEquals(400,request("scan/v2","").statusCode());
    }
    @Test void editAndReplay() throws Exception {
        var n=note();
        assertEquals(201,request(n+"0/submit","加群").statusCode());
        assertEquals(409,request(n+"0/submit","加群").statusCode());
        assertEquals(201,request(n+"1/submit","学习").statusCode());
        assertEquals(409,request(n+"1/reject","outdated").statusCode());
        assertEquals(409,request(n+"2/reject","not pending").statusCode());
    }
    @Test void appealHistory() throws Exception {
        var n=note();
        int rev=0;
        for(String action:List.of("submit","reject","appeal","approve"))
            assertEquals(201,request(n+(rev++)+"/"+action,"加群").statusCode());
        String history=request(n+"history",null).body();
        assertEquals(4,history.split("\"revision\":",-1).length-1);
        assertTrue(history.contains("\"state\":\"approved\""));
    }
    @Test void competingReviewers() throws Exception {
        var n=note();
        assertEquals(201,request(n+"0/submit","返利").statusCode());
        var pool=Executors.newFixedThreadPool(16);
        var gate=new CyclicBarrier(16);
        try {
            List<Future<Integer>> tasks=new ArrayList<>();
            for(int i=0;i<16;i++){
                String action=i%2==0?"approve":"reject";
                tasks.add(pool.submit(()->{
                    gate.await(10,TimeUnit.SECONDS);
                    return request(n+"1/"+action,"review").statusCode();
                }));
            }
            List<Integer> codes=new ArrayList<>();
            for(var f:tasks) codes.add(f.get());
            assertEquals(1,Collections.frequency(codes,201));
            assertEquals(15,Collections.frequency(codes,409));
            assertEquals(2,request(n+"history",null).body().split("\"revision\":",-1).length-1);
        } finally { pool.shutdownNow(); }
    }
    static class Score {
        int tp,fp,fn,tn;
        void add(boolean risk,boolean flagged){
            if(flagged){ if(risk) tp++; else fp++; }
            else if(risk) fn++; else tn++;
        }
        String row(String version){
            return String.format(Locale.ROOT,"|%s|%d|%d|%d|%d|%.1f%%|%.1f%%|%n",
                version,tp,fp,fn,tn,100.*tp/Math.max(1,tp+fp),100.*tp/Math.max(1,tp+fn));
        }
    }
    @Test void compare() throws Exception {
        Score[] scores={new Score(),new Score()};
        var changes=new StringBuilder();
        for(String line:Files.readAllLines(Path.of("cases.tsv"))){
            if(line.isBlank()||line.startsWith("#")) continue;
            String[] fields=line.split("\t",2);
            assertTrue(fields[0].matches("[01]"));
            boolean risk=fields[0].equals("1");
            boolean[] flags=new boolean[2];
            for(int i=0;i<2;i++){
                var r=request("scan/v"+(i+1),fields[1]);
                assertEquals(200,r.statusCode());
                var decision=r.headers().firstValue("X-State").orElseThrow();
                assertTrue(Set.of("approved","pending").contains(decision));
                flags[i]=decision.equals("pending");
                scores[i].add(risk,flags[i]);
            }
            if(flags[0]!=flags[1]){
                String kind=flags[1]==risk?"修正":risk?"新增漏判":"新增误判";
                changes.append("- ").append(kind).append(" · ").append(fields[1]).append("\n");
            }
        }
        var report="# 规则回归报告\n\n仅限当前合成样本，正类表示需要人工复审。\n\n"
            +"|规则|TP|FP|FN|TN|精确率|召回率|\n|---|---|---|---|---|---|---|\n"
            +scores[0].row("v1")+scores[1].row("v2")+"\n## 决策变化\n\n"+changes;
        Files.createDirectories(Path.of("build"));
        Files.writeString(Path.of("build/report.md"),report);
        assertTrue(scores[1].fp<=scores[0].fp && scores[1].fn<=scores[0].fn,
                   "误判或漏判总数上升，见 build/report.md");
    }
}
