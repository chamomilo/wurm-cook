package com.wurmonline.client.renderer.gui;

import java.lang.reflect.Field;

/** Keep Wurm's native caret, clipboard and selection. Re-map both endpoints
 * by digit position whenever the displayed thousands separators change. */
final class CookVolumeField {
    private static final Field INPUT=CookRecipes.field(ChamomiloUiV1TextField.class,"input");
    private static final Field CARET=CookRecipes.field(WurmInputField.class,"editPos");
    private static final Field ANCHOR=CookRecipes.field(WurmInputField.class,"selectionStart");
    private static final int LIMIT=formatted(CookExact.MAX).length()+1;
    final ChamomiloUiV1TextField field;
    private final WurmInputField input;
    private String previous="";
    private int caret;
    boolean visible;
    int amount;

    CookVolumeField(WurmCookWindow body) {
        // Allow a paste to reach validation before rejecting extra digits.
        field=new ChamomiloUiV1TextField("cook.jug.volume",110,LIMIT,
                value->sync(),value->sync());
        field.parent=body;
        input=CookRecipes.read(INPUT,field);
    }
    static String formatted(int n) { return group(Integer.toString(n)); }
    private static String group(String digits) {
        StringBuilder text=new StringBuilder();
        for (int i=0;i<digits.length();i++) {
            if (i>0 && (digits.length()-i)%3==0) text.append(' ');
            text.append(digits.charAt(i));
        }
        return text.toString();
    }
    private static String compact(String s) {
        return s.replace(" ","").replace("\u00a0","").replace("\u202f","");
    }
    private static int position(String raw,int pos,String grouped) {
        int count=compact(raw.substring(0,Math.max(0,Math.min(pos,raw.length())))).length();
        int i=0;
        while (i<grouped.length() && count>0) if (grouped.charAt(i++)!=' ') count--;
        return i;
    }
    int sync() {
        String raw=field.value();
        int pos=CookRecipes.read(CARET,input);
        if (!raw.equals(previous)) {
            String digits=compact(raw);
            boolean numeric=digits.chars().allMatch(c->c>='0' && c<='9');
            boolean overflow=raw.length()>=LIMIT || digits.length()>CookExact.DIGITS;
            String display=numeric && !overflow?group(digits):raw;
            int anchor=CookRecipes.read(ANCHOR,input);
            if (!raw.equals(display)) {
                int next=position(raw,pos,display);
                // Deleting just a separator crosses it instead of getting
                // stuck at the same position on the next Delete key.
                if (display.equals(previous) && raw.length()<display.length() && caret==pos &&
                        next<display.length() && display.charAt(next)==' ') next++;
                field.setText(display);
                try {
                    CARET.setInt(input,next);
                    ANCHOR.setInt(input,anchor==pos?next:position(raw,anchor,display));
                } catch (IllegalAccessException e) { throw new IllegalStateException(e); }
                pos=next;
            }
            previous=display;
            amount=overflow?0:CookExact.parse(digits);
            field.setInvalid(!display.isEmpty() && amount==0);
        }
        caret=pos;
        return amount;
    }
    void show(int x,int y,boolean enabled) {
        visible=true;
        field.setAvailable(enabled);
        if (field.x!=x || field.y!=y) {
            field.setLocation(x,y,110,32);
            field.layout();
        }
    }
}
