import java.util.*;
import java.lang.management.ManagementFactory;
import ru.dram.tabel.nativeapp.ranking.*;

class RankBench {
    static volatile Object sink;
    public static void main(String[] args) {
        var bean = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        for (int n : new int[]{1000,10000}) {
            Random random = new Random(45);
            List<Result> input = new ArrayList<>();
            for (int i=0;i<n;i++) input.add(new Result(1, random.nextInt(501)-250, i%23==0));
            long[] times = new long[101];
            long tid = Thread.currentThread().getId(), bytes = 0;
            for (int i=-50;i<times.length;i++) {
                if(i==0) bytes=bean.getThreadAllocatedBytes(tid);
                long start=System.nanoTime();
                sink=RankingKt.rank(input);
                if(i>=0) times[i]=System.nanoTime()-start;
            }
            bytes=(bean.getThreadAllocatedBytes(tid)-bytes)/times.length;
            Arrays.sort(times);
            System.out.printf(Locale.ROOT,"%d rows median %.3f ms p95 %.3f ms %d bytes/call hash %d%n",
                n,times[50]/1e6,times[95]/1e6,bytes,sink.hashCode());
        }
    }
}
