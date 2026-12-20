import javassist.ClassPool;
import javassist.CtClass;
import javassist.CtMethod;
import javassist.Loader;
import javassist.Modifier;

/** Separate disposable loader, with fonts, network and GPU boundaries removed. */
public final class WindowProbe {
    public static void main(String[] args) throws Throwable {
        ClassPool pool = new ClassPool(true);
        String gui = "com.wurmonline.client.renderer.gui.";
        CtClass fonts = pool.get(gui + "text.TextFont");
        fonts.getClassInitializer().setBody("{}");
        for (CtMethod m : fonts.getDeclaredMethods()) {
            if (Modifier.isAbstract(m.getModifiers())) {
                m.setBody(m.getReturnType()==CtClass.voidType ? "{}" : "{return 14;}");
            }
        }
        fonts.setModifiers(fonts.getModifiers() & ~Modifier.ABSTRACT);
        for (CtMethod m : fonts.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) && m.getReturnType()==fonts)
                m.setBody("{return new " + fonts.getName() + "();}");
        }
        pool.get(gui+"WurmComponent").getClassInitializer().setBody("{}");
        pool.get("com.wurmonline.client.options.Options").getClassInitializer().setBody("{}");
        CtClass hud = pool.get(gui+"HeadsUpDisplay");
        // The stock constructor allocates an OpenGL buffer even for a field that never paints.
        pool.get(gui+"WurmDropDown").getDeclaredConstructors()[0]
                .setBody("{super($1);this.options=$3;this.value=$2;this.maxHeight=24;}");
        CtClass pickerFonts=pool.get(gui+"text.ChamomiloUiV1Fonts");
        for (CtMethod m:pickerFonts.getDeclaredMethods("caption"))
            m.setBody("{return new "+fonts.getName()+"();}");
        hud.getDeclaredMethod("showDropdownPopupComponent").setBody("{this.dropdownPopups.add($1);}");
        hud.getDeclaredMethod("sendAction",new CtClass[]{pool.get("com.wurmonline.shared.constants.PlayerAction"),CtClass.longType})
                .setBody("{if ($1==com.wurmonline.shared.constants.PlayerAction.REPAIR) "+gui+"CookFeatureProbe.repairs.add(java.lang.Long.valueOf($2));else if ($1==com.wurmonline.shared.constants.PlayerAction.DROP) "+gui+"CookFeatureProbe.dropped.add(java.lang.Long.valueOf($2));else "+gui+"CookFeatureProbe.volumes.add(java.lang.Integer.valueOf($1.getId()));}");
        CtClass world = pool.get("com.wurmonline.client.game.World");
        if (world.getClassInitializer()!=null) world.getClassInitializer().setBody("{}");
        world.getDeclaredConstructors()[0].setBody("{this.inventoryManager=new com.wurmonline.client.game.inventory.InventoryMetaWindowManager();}");
        world.getDeclaredMethod("getServerConnection").setBody("{return null;}");
        hud.getDeclaredConstructors()[0].setBody("{this.width=1920;this.height=1080;this.components=new java.util.ArrayList();this.dropdownPopups=new java.util.ArrayList();this.world=new com.wurmonline.client.game.World(null);}");
        hud.getDeclaredMethod("toggleRecipeListWindowVisible").setBody("{this.width=123;return false;}");
        CtClass book = pool.get(gui+"RecipeListWindow");
        book.getDeclaredConstructors()[0].setBody("{super(\"Recipe list\"); this.recipes=new java.util.HashMap(); this.recipeItemList=new java.util.ArrayList();}");
        pool.get("com.wurmonline.client.game.inventory.InventoryMetaItem").getDeclaredMethod("updateDisplayName")
                .setBody("{this.displayName=this.baseName;}");
        pool.get(gui+"CookTargets").getDeclaredMethod("refresh").insertAfter(
                "{"+gui+"CookFeatureProbe.addOven(this);}");
        new Loader(pool).run(gui+"CookLayoutProbe", args);
    }
}
