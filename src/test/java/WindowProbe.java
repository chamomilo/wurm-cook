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
        pool.get("com.wurmonline.client.options.Options").getClassInitializer().setBody(
                "{allOptions=new java.util.HashMap();materialAsSuffix=new com.wurmonline.client.options.BooleanOption(\"materialAsSuffix\",new java.util.HashSet(),true);materialAsSuffix.set(true);"
                +"fontSizeDefault=new com.wurmonline.client.options.RangeOption(\"font\",new java.util.HashSet(),14,14,14);fontSizeDefault.set(14);}");
        try (java.io.InputStream in=java.nio.file.Files.newInputStream(java.nio.file.Paths.get("quickbar.class"))) {
            CtClass bar=pool.makeClass(in);
            bar.getDeclaredMethod("pressedButton").setBody("{if ($1=="+gui+
                    "PlayerStateButtons$StateButtonsProperties.COOKING) "+gui+"CookLayoutProbe.bookToggles++;}");
        }
        CtClass hud = pool.get(gui+"HeadsUpDisplay");
        // The stock constructor allocates an OpenGL buffer even for a field that never paints.
        pool.get(gui+"WurmDropDown").getDeclaredConstructors()[0]
                .setBody("{super($1);this.options=$3;this.value=$2;this.maxHeight=24;}");
        // Keep the native BML parser and radio state. Only skip GPU allocation.
        for (javassist.CtConstructor ctor:pool.get(gui+"WurmRadioButton").getDeclaredConstructors())
            ctor.instrument(new javassist.expr.ExprEditor() {
                @Override public void edit(javassist.expr.MethodCall call) throws javassist.CannotCompileException {
                    if (!call.getClassName().equals("com.wurmonline.client.renderer.backend.VertexBuffer")) return;
                    if (call.getMethodName().equals("create")) call.replace("{$_=null;}");
                    else if (call.getMethodName().equals("lock")) call.replace("{$_=java.nio.FloatBuffer.allocate(64);}");
                    else if (call.getMethodName().equals("unlock")) call.replace("{}");
                }
            });
        // Avatar2 can supply an older shared UI v1. Keep the actual font factory
        // and label renderer, replacing only the native atlas and GPU drawing.
        CtClass pickerFonts=pool.get(gui+"text.ChamomiloUiV1Fonts");
        for (CtMethod m:pickerFonts.getDeclaredMethods("body")) pickerFonts.removeMethod(m);
        CtClass simple=pool.get(gui+"text.SimpleTextFont");
        simple.getDeclaredConstructors()[0].setBody("{super();}");
        for (CtMethod m:simple.getDeclaredMethods("getWidth")) m.setBody("{return 14;}");
        simple.getDeclaredMethod("getHeight").setBody("{return 18;}");
        simple.getDeclaredMethod("getAscent").setBody("{return 14;}");
        simple.getDeclaredMethod("drawString").setBody("{"+gui+"CookLayoutProbe.painted.add($2);return 14;}");
        hud.getDeclaredMethod("showDropdownPopupComponent").setBody("{this.dropdownPopups.add($1);}");
        hud.getDeclaredMethod("setActiveToolItem").setBody("{"+gui+"CookFeatureProbe.activeTool=$1.getId();}");
        hud.getDeclaredMethod("popupRequested",new CtClass[]{CtClass.intType,CtClass.intType,pool.get("java.lang.String"),CtClass.longType})
                .setBody("{"+gui+"CookFeatureProbe.menuTarget=$4;}");
        hud.getDeclaredMethod("sendAction",new CtClass[]{pool.get("com.wurmonline.shared.constants.PlayerAction"),CtClass.longType})
                .setBody("{if ($1==com.wurmonline.shared.constants.PlayerAction.REPAIR) "+gui+"CookFeatureProbe.repairs.add(java.lang.Long.valueOf($2));else if ($1==com.wurmonline.shared.constants.PlayerAction.FILET) "+gui+"CookFeatureProbe.fillets.add(java.lang.Long.valueOf($2));else if ($1==com.wurmonline.shared.constants.PlayerAction.DROP) "+gui+"CookFeatureProbe.dropped.add(java.lang.Long.valueOf($2));else "+gui+"CookFeatureProbe.volumes.add(java.lang.Integer.valueOf($1.getId()));}");
        CtClass world = pool.get("com.wurmonline.client.game.World");
        if (world.getClassInitializer()!=null) world.getClassInitializer().setBody("{}");
        world.getDeclaredConstructors()[0].setBody("{this.inventoryManager=new com.wurmonline.client.game.inventory.InventoryMetaWindowManager();}");
        CtClass connection=pool.get("com.wurmonline.client.comm.SimpleServerConnectionClass");
        connection.getDeclaredConstructors()[0].setBody("{}");
        connection.getDeclaredMethod("sendBmlResponse").setBody("{"+gui+"CookLayoutProbe.captureAnswer($1,$2);}");
        world.getDeclaredMethod("getServerConnection").setBody("{return "+gui+"CookLayoutProbe.server;}");
        hud.getDeclaredConstructors()[0].setBody("{this.width=1920;this.height=1080;this.xmlParser=new com.wurmonline.client.bml.XMLParser();this.components=new java.util.ArrayList();this.dropdownPopups=new java.util.ArrayList();this.world=new com.wurmonline.client.game.World(null);}");
        hud.getDeclaredMethod("toggleRecipeListWindowVisible").setBody("{this.width=123;return false;}");
        hud.getDeclaredMethod("openRecipeListWindowVisible").setBody("{this.components.add(this.recipeListWindow);}");
        hud.getDeclaredMethod("hideComponent").setBody("{this.components.remove($1);}");
        CtClass book = pool.get(gui+"RecipeListWindow");
        book.getDeclaredConstructors()[0].setBody("{super(\"Recipe list\"); this.recipes=new java.util.HashMap(); this.recipeItemList=new java.util.ArrayList();}");
        book.getDeclaredMethod("sendRecipeFavourite").setBody("{"
                +"com.wurmonline.client.renderer.gui.Recipe recipe=(com.wurmonline.client.renderer.gui.Recipe)this.recipes.get(java.lang.Short.valueOf($1));"
                +"if(recipe!=null)recipe.setIsFavourite($2);"
                +"for(java.util.Iterator it=this.recipeItemList.iterator();it.hasNext();){com.wurmonline.client.renderer.gui.RecipeListItem row=(com.wurmonline.client.renderer.gui.RecipeListItem)it.next();if(row.getRecipeId()==$1)row.setIsFavourite($2);}}" );
        pool.get(gui+"CookTargets").getDeclaredMethod("refresh").insertAfter(
                "{"+gui+"CookFeatureProbe.addOven(this);}");
        new Loader(pool).run(gui+"CookLayoutProbe", args);
    }
}
