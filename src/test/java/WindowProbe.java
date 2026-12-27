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
        try (java.io.InputStream in=java.nio.file.Files.newInputStream(java.nio.file.Paths.get("inventoryItem.class"))) {
            pool.makeClass(in);
        }
        try (java.io.InputStream in=java.nio.file.Files.newInputStream(java.nio.file.Paths.get("inventory.class"))) {
            pool.makeClass(in);
        }
        try (java.io.InputStream in=java.nio.file.Files.newInputStream(java.nio.file.Paths.get("connection.class"))) {
            pool.makeClass(in);
        }
        try (java.io.InputStream in=java.nio.file.Files.newInputStream(java.nio.file.Paths.get("player.class"))) {
            pool.makeClass(in);
        }
        CtClass fonts = pool.get(gui + "text.TextFont");
        // Keep Remastered's real catalogue and raster selection. Replace only the GL upload.
        pool.get("com.wurmonline.client.resources.textures.ImageTextureLoader").getDeclaredMethod("loadNowrapNearestTexture")
                .setBody("{return "+gui+"CookSnapshotPaint.upload($1);}");
        // The offline client has no XML colour palette for material-tinted inventory icons.
        CtClass colours=pool.get("com.wurmonline.client.renderer.ItemColorsXml");
        colours.getClassInitializer().setBody("{}");
        colours.getDeclaredMethod("findItemColor").setBody("{return null;}");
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
        simple.getDeclaredMethod("drawString").setBody("{if($8!=1f)throw new IllegalStateException(\"Text alpha\");"
                +gui+"CookLayoutProbe.painted.add($2);return 14;}");
        // Check the field and the detached item list independently, before the GPU boundary.
        CtClass canvas=pool.get(gui+"ChamomiloUiV1Canvas");
        canvas.getDeclaredMethod("fill").setBody("{if($2!=1f)throw new IllegalStateException(\"Picker alpha\");}");
        canvas.getDeclaredMethod("texture").setBody("{if($3!=1f)throw new IllegalStateException(\"Field alpha\");return true;}");
        hud.getDeclaredMethod("showDropdownPopupComponent").setBody("{this.dropdownPopups.add($1);}");
        hud.getDeclaredMethod("setActiveToolItem").setBody("{"+gui+"CookFeatureProbe.activeTool=$1.getId();}");
        // Keep both native popupRequested overloads and sendPopupAction. Skip the
        // popup renderer and the asynchronous request for server-supplied actions.
        hud.getDeclaredMethod("doPopupRequest").setBody("{this.popupTargets=$5;"+gui+"CookFeatureProbe.menuTarget=$4;}");
        hud.getDeclaredMethod("sendAction",new CtClass[]{pool.get("com.wurmonline.shared.constants.PlayerAction"),CtClass.longType})
                .setBody("{if ($1==com.wurmonline.shared.constants.PlayerAction.REPAIR) "+gui+"CookFeatureProbe.repairs.add(java.lang.Long.valueOf($2));else if ($1==com.wurmonline.shared.constants.PlayerAction.FILET) "+gui+"CookFeatureProbe.fillets.add(java.lang.Long.valueOf($2));else if ($1==com.wurmonline.shared.constants.PlayerAction.DROP) "+gui+"CookFeatureProbe.dropped.add(java.lang.Long.valueOf($2));else "+gui+"CookFeatureProbe.volumes.add(java.lang.Integer.valueOf($1.getId()));}");
        CtClass world = pool.get("com.wurmonline.client.game.World");
        if (world.getClassInitializer()!=null) world.getClassInitializer().setBody("{}");
        CtClass player=pool.get("com.wurmonline.client.game.PlayerObj");
        if (player.getClassInitializer()!=null) player.getClassInitializer().setBody("{}");
        player.getDeclaredConstructors()[0].setBody("{this.worldused=$1;this.keys=new java.util.HashSet();this.tempKeys=new java.util.HashSet();}");
        world.getDeclaredMethod("getHud").setBody("{return "+gui+"CookLayoutProbe.keyHud;}");
        world.getDeclaredMethod("sendLocalAction").setBody("{if($1==com.wurmonline.shared.constants.PlayerAction.STOP) "+
                gui+"CookLayoutProbe.stops++;}");
        hud.getDeclaredMethod("toggleMainMenu").setBody("{"+gui+"CookLayoutProbe.menus++;return true;}");
        player.getDeclaredMethod("getPlayerName").setBody("{return \"CookTester\";}");
        world.getDeclaredConstructors()[0].setBody("{this.inventoryManager=new com.wurmonline.client.game.inventory.InventoryMetaWindowManager();"+
                "this.player=new com.wurmonline.client.game.PlayerObj(this);this.serverName=\"Test world\";}");
        CtClass connection=pool.get("com.wurmonline.client.comm.SimpleServerConnectionClass");
        connection.getDeclaredConstructors()[0].setBody("{this.serverConnectionListener=$1;}");
        connection.getDeclaredMethod("isLoggedIn").setBody("{return this.serverConnectionListener!=null;}");
        // Keep both the loader's manual-open hooks and Wurm's actual action
        // encoding. Replace only the socket, so an invalid source fails the test.
        for (String name:new String[]{"sendAction","sendSingleAction"})
            connection.getDeclaredMethod(name).instrument(new javassist.expr.ExprEditor() {
                @Override public void edit(javassist.expr.MethodCall call) throws javassist.CannotCompileException {
                    if (call.getMethodName().equals("getBuffer")) call.replace("{$_="+gui+"CookScanProbe.wire;}");
                    else if (call.getMethodName().equals("reallySend")) call.replace("{"+gui+"CookScanProbe.sent();}");
                }
            });
        connection.getDeclaredMethod("sendInventoryWindowClosed").setBody("{"+gui+"CookScanProbe.closed.add(Long.valueOf($1));}");
        connection.getDeclaredMethod("sendOpenInventory").setBody("{"+gui+"CookScan.expanding(this,$1,$2);"
                +gui+"CookScanProbe.expanded($1,$2);}");
        hud.getDeclaredMethod("addInventoryWindow").setBody("{if(!"+gui+"CookScan.opened(this,$1))"
                +gui+"CookScanProbe.shown.add(Long.valueOf($1.getWindowId()));}");
        hud.getDeclaredMethod("removeInventoryWindow").setBody("{}");
        world.getDeclaredMethod("getPlayerPosX").setBody("{return "+gui+"CookScanProbe.x;}");
        world.getDeclaredMethod("getPlayerPosY").setBody("{return 0f;}");
        world.getDeclaredMethod("getPlayerPosH").setBody("{return 0f;}");
        world.getDeclaredMethod("getPlayerLayer").setBody("{return "+gui+"CookScanProbe.layer;}");
        String cell="com.wurmonline.client.renderer.cell.";
        pool.get(cell+"CellRenderable").getDeclaredConstructors()[0].setBody("{}");
        pool.get(cell+"StaticModelRenderable").getDeclaredConstructors()[0].setBody("{super();this.x=$2;this.h=$3;this.y=$4;}");
        pool.get(cell+"GroundItemCellRenderable").getDeclaredConstructors()[0].setBody(
                "{super($1.getModelName(),$1.getX(),$1.getH(),$1.getY(),0f,$1.getLayer(),1f);this.item=$1;}");
        connection.getDeclaredMethod("sendBmlResponse").setBody("{"+gui+"CookLayoutProbe.captureAnswer($1,$2);}");
        world.getDeclaredMethod("getServerConnection").setBody("{return "+gui+"CookLayoutProbe.server;}");
        hud.getDeclaredConstructors()[0].setBody("{this.width=1920;this.height=1080;this.xmlParser=new com.wurmonline.client.bml.XMLParser();this.components=new java.util.ArrayList();this.popups=new java.util.ArrayList();this.dropdownPopups=new java.util.ArrayList();this.world=new com.wurmonline.client.game.World(null);}");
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
        // Rendering can now dispatch as well as ticking. Use the same simulated
        // time in a frame and the corresponding tick, independent of CPU speed.
        pool.get(gui+"CookPanel").getDeclaredMethod("now").insertBefore(
                "{if("+gui+"CookScanProbe.clock>0)return "+gui+"CookScanProbe.clock;}");
        pool.get(gui+"CookPanel").getDeclaredMethod("tick").insertBefore(
                "{if("+gui+"CookScanProbe.clock>0)"+gui+"CookScanProbe.clock=$3;}");
        Loader loader=new Loader(pool);
        loader.run(gui+"CookFoodNamesProbe",args);
        loader.run(gui+"CookLayoutProbe", args);
        loader.run(gui+"CookScanProbe", args);
        loader.run(gui+"CookIconProbe", args);
    }
}
