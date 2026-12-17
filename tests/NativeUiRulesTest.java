package ru.voiceflow;
public final class NativeUiRulesTest {
    private static void ok(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args){
        ok(NativeUiRules.control("Отправить, кнопка","отправить"));
        ok(!NativeUiRules.control("Отправить отчёт","отправить"));
        ok(NativeUiRules.id("com.openai.chatgpt:id/send_button","send"));
        ok(!NativeUiRules.id("com.openai.chatgpt:id/voice_button","send"));
        ok(NativeUiRules.exact(" Мой чат ","мой чат"));
        ok(!NativeUiRules.exact("Мой чат 2","мой чат"));
        ok(NativeUiRules.file("VF-abcdef1234.wav, 80 KB","VF-abcdef1234.wav"));
        ok(!NativeUiRules.file("old-VF-abcdef1234.wav","VF-abcdef1234.wav"));
        ok(!NativeUiRules.file("VF-abcdef1234.wav.bak","VF-abcdef1234.wav"));
        ok(NativeUiRules.attachment("VF-abcdef1234…","VF-abcdef1234.wav"));
        ok(!NativeUiRules.attachment("VF-abcdef123…","VF-abcdef1234.wav"));
        ok(NativeUiRules.swipeOrder(0)[0]==-1&&NativeUiRules.swipeOrder(0)[1]==1);
        ok(NativeUiRules.swipeOrder(1)[0]==1);
        ok(NativeUiRules.sendAllowed(true,true,true,false));
        ok(!NativeUiRules.sendAllowed(true,false,true,false));
        ok(!NativeUiRules.sendAllowed(true,true,true,true));
        ok(!NativeUiRules.sendAllowed(true,true,false,false));
        System.out.println("NativeUiRulesTest OK");
    }
}
