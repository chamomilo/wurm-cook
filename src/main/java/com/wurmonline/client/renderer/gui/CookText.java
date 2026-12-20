package com.wurmonline.client.renderer.gui;

import java.util.HashMap;
import java.util.Map;

/** UI labels only. Player labels and recipe data belong to the server. */
final class CookText {
    private static final Map<String,String[]> labels=new HashMap<>();
    private static void add(String en,String ru,String de,String pt) { labels.put(en,new String[]{ru,de,pt}); }
    static String pinHint(String type) {
        return "Tick here if you'd like to always use this specific "+type+" for this recipe. Untick to enable the selection button.";
    }
    static {
        add("Choose recipe","Выбрать рецепт","Rezept wählen","Escolher receita");
        add("Known recipes","Открытые рецепты","Bekannte Rezepte","Receitas conhecidas");
        add("No known recipes","Нет рецептов","Keine Rezepte","Nenhuma receita");
        add("Select recipe","Выбрать рецепт","Rezept wählen","Usar receita");
        add("Close","Закрыть","Schließen","Fechar");
        add("Back","Назад","Zurück","Voltar");
        add("Previous step","Предыдущий шаг","Voriger Schritt","Etapa anterior");
        add("Container","Посуда","Gefäß","Recipiente");
        add("Cooker","Нагреватель","Feuerstelle","Aquecimento");
        add("Heater","Нагреватель","Feuerstelle","Aquecimento");
        add("or","или","oder","ou");
        add("Fill measuring jug","Наполнить кувшин","Messkrug füllen","Encher jarro");
        add("Fill","Набрать","Füllen","Encher");
        add("To","В","In","Para");
        add("Return","Вернуть","Zurück","Devolver");
        add("On ground","На землю","Auf den Boden","No chão");
        add("Original source unavailable","Исходная ёмкость недоступна","Ursprungsgefäß nicht verfügbar","Recipiente de origem indisponível");
        add("Drop liquid here","Перетащите жидкость сюда","Flüssigkeit hier ablegen","Solte o líquido aqui");
        add("Name","Название","Name","Nome");
        add("Weight","Вес","Gewicht","Peso");
        add("Select volume","Выберите объём","Volumen wählen","Escolher volume");
        add("Empty jug first","Сначала опорожните кувшин","Krug zuerst leeren","Esvazie o jarro");
        add("Empty","Пусто","Leer","Vazio");
        add("Ingredients ready","Всё готово","Zutaten bereit","Ingredientes prontos");
        add("One or more items of any type from below","Один или несколько любых продуктов из списка","Eine oder mehrere der folgenden Zutaten","Um ou mais itens de qualquer tipo abaixo");
        add("Cook","Приготовить","Kochen","Cozinhar");
        add("Put to","Поместить в","In","Levar a");
        add("Add","Добавить","Zugeben","Adicionar");
        add("Issues","Ошибки","Probleme","Problemas");
        add("Distribution complete","Всё распределено","Fertig verteilt","Distribuição completa");
        add("Distribute evenly","Распределять поровну","Gleichmäßig verteilen","Distribuir igualmente");
        add("Whole pile","Вся стопка","Ganzer Stapel","Pilha inteira");
        add("Container full","Посуда заполнена","Behälter voll","Recipiente cheio");
        add("Waiting for inventory","Ждём обновления","Warte auf Inventar","Aguardando inventário");
        add("Ingredients","Ингредиенты","Zutaten","Ingredientes");
        add("Tool","Инструмент","Werkzeug","Ferramenta");
        add("Press to select","Выбрать","Auswählen","Selecionar");
        add("Use highest Ql from this source","Выбирать из этого источника предмет с наивысшим Ql","Höchste Ql aus dieser Quelle verwenden","Usar o item de maior Ql desta fonte");
        add("Select a source","Выберите источник","Quelle wählen","Escolha uma fonte");
        add("From","Из","Aus","De");
        add("Distance","Расстояние","Entfernung","Distância");
        add("Lit","Горит","Brennt","Aceso");
        add("Not Lit","Не горит","Aus","Apagado");
        add(pinHint("tool"),"Отметьте, чтобы всегда использовать этот инструмент для этого рецепта. Снимите отметку, чтобы включить кнопку выбора.","Ankreuzen, um für dieses Rezept immer dieses Werkzeug zu verwenden. Zum Auswählen das Häkchen entfernen.","Marque para sempre usar esta ferramenta nesta receita. Desmarque para ativar a seleção.");
        add(pinHint("container"),"Отметьте, чтобы всегда использовать эту посуду для этого рецепта. Снимите отметку, чтобы включить кнопку выбора.","Ankreuzen, um für dieses Rezept immer dieses Gefäß zu verwenden. Zum Auswählen das Häkchen entfernen.","Marque para sempre usar este recipiente nesta receita. Desmarque para ativar a seleção.");
        add(pinHint("heater"),"Отметьте, чтобы всегда использовать этот нагреватель для этого рецепта. Снимите отметку, чтобы включить кнопку выбора.","Ankreuzen, um für dieses Rezept immer diese Feuerstelle zu verwenden. Zum Auswählen das Häkchen entfernen.","Marque para sempre usar esta fonte de calor nesta receita. Desmarque para ativar a seleção.");
        add("Repair","Починить","Reparieren","Reparar");
        add("No required item in your inventory","В вашем инвентаре нет нужного предмета","Kein passender Gegenstand in deinem Inventar","Item necessário ausente do seu inventário");
        add("Unavailable","Недоступно","Nicht verfügbar","Indisponível");
        add("No heater in reach","Нет нагревателя поблизости","Keine Feuerstelle in Reichweite","Sem fonte de calor por perto");
        add("Active","Активный","Aktiv","Ativo");
        add("Target","Цель","Ziel","Alvo");
        add("Mandatory","Обязательно","Pflicht","Obrigatório");
        add("Optional","По желанию","Optional","Opcional");
        add("Zero or one","До одного","Bis zu eins","Zero ou um");
        add("One of","Один из","Eines von","Um de");
        add("One or more","Один и более","Mind. eins","Um ou mais");
        add("Any","Любой","Beliebig","Qualquer");
        add("Output","Куда положить","Ausgabe","Destino");
        add("Main Inventory","Инвентарь","Inventar","Inventário");
        add("Drop a container","Перетащите контейнер","Behälter ablegen","Arraste o recipiente");
        add("Drop result","Перенести","Ablegen","Transferir");
        add("Drop a finished item","Перетащите готовый предмет","Fertigen Gegenstand ablegen","Arraste o produto pronto");
        add("Auto · next","Авто · 1 раз","Auto · einmal","Auto · 1 vez");
        add("Stop","Остановить","Stoppen","Parar");
        add("Track one batch","Перенести следующую партию","Nächste Charge übertragen","Transferir o próximo lote");
        add("Tracking next batch","Жду следующую партию","Warte auf nächste Charge","Aguardando o próximo lote");
        add("Moving…","Перенос…","Übertragen…","Transferindo…");
        add("Open inventory","Открыть инвентарь","Inventar öffnen","Abrir inventário");
        add("Expand","Содержимое","Inhalt","Conteúdo");
        add("Fallback → Main Inventory","При отказе → Инвентарь","Bei Fehler → Inventar","Se falhar → Inventário");
        add("Normal rarity only","Только обычные предметы","Nur gewöhnliche Qualität","Só itens comuns");
        add("Out of reach","Вне доступа","Außer Reichweite","Fora de alcance");
        add("Rarity","Редкость","Seltenheit","Raridade");
        add("Food","Еда","Nahrung","Alimento");
        add("Non-food","Не еда","Keine Nahrung","Não comestível");
        add("Not bulk","Не для закромов","Kein Schüttgut","Não é granel");
        add("Processed food","Обработано","Verarbeitet","Processado");
        add("Prepared dish","Блюдо","Gericht","Prato");
        add("Liquid needs a vessel","Нужен сосуд","Gefäß nötig","Requer recipiente");
        add("Check destination","Проверьте контейнер","Ziel prüfen","Verifique o destino");
        add("Main Inventory refused","Инвентарь не принял","Inventar abgelehnt","Inventário recusou");
        add("Choose a reachable container","Нужен доступный контейнер","Erreichbaren Behälter wählen","Escolha um recipiente ao alcance");
        add("Enlarge window","Увеличьте окно","Fenster vergrößern","Amplie a janela");
    }
    String get(String s,String locale) {
        if (locale==null || locale.startsWith("en")) return s;
        int idx=locale.startsWith("ru")?0:locale.startsWith("de")?1:locale.startsWith("pt")?2:-1;
        if (idx<0) return s;
        String[] parts=s.split(" → | / ",2);
        String[] translations=labels.get(parts[0]);
        String text=translations==null?parts[0]:translations[idx];
        return parts.length==1?text:text+(s.contains(" → ")?" → "+get(parts[1],locale):" / "+parts[1]);
    }
}
