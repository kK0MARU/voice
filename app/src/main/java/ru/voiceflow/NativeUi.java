package ru.voiceflow;

import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.*;

final class NativeUi {
    final AccessibilityNodeInfo root;
    final Rect screen=new Rect();
    final List<AccessibilityNodeInfo> nodes=new ArrayList<>();
    NativeUi(AccessibilityNodeInfo r){root=r;r.getBoundsInScreen(screen);walk(r,0);}
    private void walk(AccessibilityNodeInfo n,int d){
        if(n==null||d>48||nodes.size()>1500)return;
        if(n.isVisibleToUser())nodes.add(n);
        for(int i=0;i<n.getChildCount();i++)walk(n.getChild(i),d+1);
    }
    static String value(AccessibilityNodeInfo n){return n.getText()==null?"":n.getText().toString();}
    static Rect bounds(AccessibilityNodeInfo n){Rect r=new Rect();n.getBoundsInScreen(r);return r;}
    static boolean same(String a,String b){return SessionRules.canonicalText(a).equals(SessionRules.canonicalText(b));}
    static boolean control(AccessibilityNodeInfo n,String[] labels){
        for(String l:labels)if(NativeUiRules.control(n.getText(),l)||NativeUiRules.control(n.getContentDescription(),l)
            ||NativeUiRules.control(n.getHintText(),l)||NativeUiRules.id(n.getViewIdResourceName(),l))return true;
        return false;
    }
    boolean has(String[] labels){for(AccessibilityNodeInfo n:nodes)if(control(n,labels))return true;return false;}
    boolean exactVisible(String s){for(AccessibilityNodeInfo n:nodes)if(!n.isEditable()&&(NativeUiRules.exact(n.getText(),s)||NativeUiRules.exact(n.getContentDescription(),s)))return true;return false;}
    boolean attached(String name){
        for(AccessibilityNodeInfo n:nodes)if(!n.isEditable()&&(NativeUiRules.attachment(n.getText(),name)||NativeUiRules.attachment(n.getContentDescription(),name)))return true;return false;
    }
    private AccessibilityNodeInfo touchTarget(AccessibilityNodeInfo n){
        if(!n.isEnabled()||bounds(n).isEmpty())return null;
        // A text-only Compose node can still be tapped. Prefer its nearest bounded clickable row.
        AccessibilityNodeInfo a=n;
        for(int d=0;a!=null&&d<4;d++,a=a.getParent()){
            Rect b=bounds(a);
            if(a.isClickable()&&a.isEnabled()&&a.isVisibleToUser()&&!b.isEmpty()&&b.height()<screen.height()*0.43)return a;
        }
        return n;
    }
    private static boolean sameTarget(AccessibilityNodeInfo a,AccessibilityNodeInfo b){
        if(a.equals(b))return true;Rect x=bounds(a),y=bounds(b);
        return x.equals(y)||(Math.abs(x.centerX()-y.centerX())<8&&Math.abs(x.centerY()-y.centerY())<8);
    }
    private interface Match{boolean test(AccessibilityNodeInfo n);}
    private List<AccessibilityNodeInfo> matches(Match m,boolean excludeEdit){
        ArrayList<AccessibilityNodeInfo> a=new ArrayList<>();
        for(AccessibilityNodeInfo n:nodes){
            if(!m.test(n)||!n.isEnabled()||excludeEdit&&n.isEditable())continue;
            AccessibilityNodeInfo t=touchTarget(n);if(t==null||excludeEdit&&hasEdit(t,0))continue;
            boolean found=false;for(AccessibilityNodeInfo prior:a)if(sameTarget(t,prior)){found=true;break;}
            if(!found)a.add(t);
        }
        return a;
    }
    AccessibilityNodeInfo control(String[] labels){List<AccessibilityNodeInfo> a=matches(n->control(n,labels),false);return a.size()==1?a.get(0):null;}
    List<AccessibilityNodeInfo> title(String title){return matches(n->NativeUiRules.exact(n.getText(),title)||NativeUiRules.exact(n.getContentDescription(),title),true);}
    AccessibilityNodeInfo file(String name){
        List<AccessibilityNodeInfo> a=matches(n->NativeUiRules.file(n.getText(),name)||NativeUiRules.file(n.getContentDescription(),name),true);
        return a.size()==1?a.get(0):null;
    }
    int controls(String[] labels){return matches(n->control(n,labels),false).size();}
    private static boolean hasEdit(AccessibilityNodeInfo n,int depth){
        if(n==null||depth>5)return false;if(n.isEditable())return true;
        for(int i=0;i<n.getChildCount();i++)if(hasEdit(n.getChild(i),depth+1))return true;return false;
    }
    AccessibilityNodeInfo searchEdit(){
        List<AccessibilityNodeInfo> a=new ArrayList<>();
        for(AccessibilityNodeInfo n:nodes)if(n.isEditable()&&n.isEnabled()&&!n.isPassword()&&bounds(n).centerY()<screen.top+screen.height()*0.5)a.add(n);
        return a.size()==1?a.get(0):null;
    }
    AccessibilityNodeInfo composer(String[] hints){
        AccessibilityNodeInfo exact=ChatDispatch.unique(root,true);
        if(exact!=null&&bounds(exact).centerY()>screen.top+screen.height()*0.25)return exact;
        ArrayList<AccessibilityNodeInfo> a=new ArrayList<>();
        for(AccessibilityNodeInfo n:nodes)if(n.isEditable()&&n.isEnabled()&&!n.isPassword()){
            Rect b=bounds(n);
            if(b.centerY()>screen.top+screen.height()*0.30&&(control(n,hints)||b.width()>screen.width()*0.30))a.add(n);
        }
        return a.size()==1?a.get(0):null;
    }
    /** The paperclip/plus icon may be unlabeled; choose just one small left-side control next to the verified composer. */
    AccessibilityNodeInfo attachmentFallback(AccessibilityNodeInfo c){
        if(c==null)return null;Rect editor=bounds(c);ArrayList<AccessibilityNodeInfo> a=new ArrayList<>();
        for(AccessibilityNodeInfo n:nodes){
            if(!n.isEnabled()||!n.isClickable()||n.isEditable())continue;
            if(!NativeUiRules.label(n.getText()).isEmpty()||!NativeUiRules.label(n.getContentDescription()).isEmpty())continue;
            Rect b=bounds(n);
            if(b.width()>0&&b.height()>0&&b.width()<screen.width()*0.20&&b.height()<screen.height()*0.14&&
                b.centerX()<screen.left+screen.width()*0.24&&b.centerY()>=editor.top-screen.height()*0.025&&b.centerY()<=editor.bottom+screen.height()*0.13)a.add(n);
        }
        return a.size()==1?a.get(0):null;
    }
    String diagnostics(){
        LinkedHashSet<String> a=new LinkedHashSet<>();
        for(AccessibilityNodeInfo n:nodes){
            if(a.size()>=45)break;
            if(!n.isClickable()&&!n.isEditable()&&n.getContentDescription()==null)continue;
            String s=n.isEditable()?NativeUiRules.label(n.getHintText()):NativeUiRules.label(n.getContentDescription());
            if(s.isEmpty()&&n.isClickable())s=NativeUiRules.label(n.getText());
            String id=NativeUiRules.label(n.getViewIdResourceName());
            if(s.length()>80)s=s.substring(0,80)+"…";
            if(s.isEmpty()&&id.isEmpty()&&!n.isClickable())continue;
            a.add((s.isEmpty()?"[без подписи]":s)+(id.isEmpty()?"":" #"+id.substring(id.lastIndexOf('/')+1))+" "+bounds(n).toShortString());
        }
        return String.join("\n",a);
    }
}
