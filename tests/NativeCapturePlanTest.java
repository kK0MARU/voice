package ru.voiceflow;
public final class NativeCapturePlanTest {
    private static void ok(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args){
        NativeCapturePlan p=new NativeCapturePlan();
        ok(!p.apply("end"));ok(!p.apply("begin"));ok(!p.apply("stop"));
        ok(p.apply("launch"));ok(!p.apply("launch"));ok(p.active&&!p.open);
        p.samples=16000;ok(p.apply("begin"));ok(!p.apply("begin"));
        p.samples=48000;ok(p.apply("end"));ok(p.tasks.size()==1&&!p.open);
        ok(!p.apply("end"));p.samples=64000;ok(p.apply("begin"));
        p.samples=80000;ok(p.apply("stop"));ok(!p.active&&!p.open&&p.tasks.size()==2);
        ok(p.marks().contains("00:01.0 — 00:03.0"));
        ok(p.marks().contains("00:04.0 — 00:05.0"));
        ok(NativeCapturePlan.prompt("test-id",p.marks()).contains("test-id"));
        ok(p.apply("launch"));ok(p.tasks.isEmpty()&&p.samples==0);
        ok(p.apply("begin"));ok(p.apply("end"));ok(p.tasks.isEmpty());
        ok(NativeCapturePlan.MAX_SAMPLES==5600000L);
        System.out.println("NativeCapturePlanTest OK");
    }
}
