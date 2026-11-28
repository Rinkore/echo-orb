package com.echobounce.client;

import com.echobounce.EchoBounceOrbMod;
import com.echobounce.item.RuneItem;
import com.echobounce.registry.ModCreativeTabs;
import com.echobounce.rune.RuneCategory;
import com.echobounce.rune.RuneDefinition;
import com.echobounce.rune.RuneRegistry;
import com.echobounce.rune.RuneSubcategory;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.WeakHashMap;
import java.util.stream.Stream;

/** In-tab selectors that use rune definitions rather than Forge's partial tag search. */
@Mod.EventBusSubscriber(modid = EchoBounceOrbMod.MOD_ID, value = Dist.CLIENT)
public final class CreativeRuneFilters {
    private static final String KEY = "gui.echo_orb.creative.";
    private static final List<Role> ROLES = Stream.concat(Stream.of(new Role(null)),
            Arrays.stream(RuneCategory.values()).map(Role::new)).toList();
    private static final School ALL_SCHOOLS = new School(null);
    private static final WeakHashMap<CreativeModeInventoryScreen, Filters> OPEN = new WeakHashMap<>();

    private record Role(RuneCategory value) {
        Component label() {
            return value == null ? Component.translatable(KEY + "all_roles")
                    : Component.translatable(value.getTranslationKey()).withStyle(style -> style.withColor(value.getRgbColor()));
        }
    }

    private record School(RuneSubcategory value) {
        Component label() {
            return value == null ? Component.translatable(KEY + "all_schools")
                    : Component.translatable(value == RuneSubcategory.META ? KEY + "meta_short" : value.getTranslationKey())
                            .withStyle(style -> style.withColor(value.getRgbColor()));
        }
    }

    private static final class Filters {
        Role role = ROLES.get(0);
        School school = ALL_SCHOOLS;
        final CycleButton<Role> roles;
        final Button schools;
        String appliedQuery = "";
        Collection<ItemStack> sourceItems;
        List<ItemStack> filteredItems = List.of();

        Filters(CreativeModeInventoryScreen screen) {
            int x = screen.getGuiLeft() + 4;
            int y = screen.getGuiTop() + 3;
            var ref = new WeakReference<>(screen);
            roles = CycleButton.<Role>builder(Role::label).withValues(ROLES).withInitialValue(role)
                    .displayOnlyValue().create(x, y, 49, 13, Component.translatable(KEY + "role"), (button, value) -> {
                        var current = ref.get();
                        if (current != null) selectRole(current, value);
                    });
            schools = Button.builder(school.label(), button -> {
                        var current = ref.get();
                        if (current != null) cycleSchool(current);
                    }).bounds(x + 51, y, 49, 13).build();
            roles.setTooltip(Tooltip.create(Component.translatable(KEY + "role")));
            schools.setTooltip(Tooltip.create(Component.translatable(KEY + "school")));
        }

        void selectRole(CreativeModeInventoryScreen screen, Role value) {
            role = value;
            school = ALL_SCHOOLS;
            schools.setMessage(school.label());
            apply(screen);
        }

        void cycleSchool(CreativeModeInventoryScreen screen) {
            List<School> options = Stream.concat(Stream.of(ALL_SCHOOLS), Arrays.stream(RuneSubcategory.values())
                    .filter(value -> role.value() == null || value.fits(role.value())).map(School::new)).toList();
            int direction = Screen.hasShiftDown() ? -1 : 1;
            school = options.get(Math.floorMod(options.indexOf(school) + direction, options.size()));
            schools.setMessage(school.label());
            apply(screen);
        }

        void apply(CreativeModeInventoryScreen screen) {
            ResourceLocation tag = school.value() != null ? ModCreativeTabs.schoolTag(role.value(), school.value())
                    : role.value() != null ? ModCreativeTabs.categoryTag(role.value()) : null;
            appliedQuery = tag == null ? "" : "#" + tag;
            sourceItems = null;
            NativeSearch.setQuery(screen, appliedQuery);
            if (!appliedQuery.isEmpty()) {
                updateItems(screen);
            }
        }

        void updateItems(CreativeModeInventoryScreen screen) {
            var tabItems = ModCreativeTabs.MAIN_TAB.get().getDisplayItems();
            if (tabItems != sourceItems) {
                sourceItems = tabItems;
                filteredItems = tabItems.stream()
                        .filter(stack -> stack.getItem() instanceof RuneItem rune
                                && matches(rune.getDefinition(), role.value(), school.value()))
                        .toList();
            }
            NativeSearch.showItems(screen, filteredItems);
        }
    }

    @SubscribeEvent
    public static void init(ScreenEvent.Init.Post event) {
        if (event.getScreen() instanceof CreativeModeInventoryScreen screen) {
            var filters = new Filters(screen);
            var previous = OPEN.put(screen, filters);
            if (previous != null && NativeSearch.isEchoTab()) {
                // Resize restores the previous search text after Init.Post.
                filters.appliedQuery = previous.appliedQuery;
                filters.role = previous.role;
                filters.school = previous.school;
                filters.roles.setValue(filters.role);
                filters.schools.setMessage(filters.school.label());
            }
            event.addListener(filters.roles);
            event.addListener(filters.schools);
            setButtonsVisible(filters, NativeSearch.isEchoTab());
        }
    }

    @SubscribeEvent
    public static void render(ScreenEvent.Render.Pre event) {
        if (event.getScreen() instanceof CreativeModeInventoryScreen screen) {
            var filters = OPEN.get(screen);
            if (filters != null) updateVisibility(screen, filters);
        }
    }

    private static void updateVisibility(CreativeModeInventoryScreen screen, Filters filters) {
        boolean visible = NativeSearch.isEchoTab();
        if (!filters.appliedQuery.isEmpty()
                && (!visible || !filters.appliedQuery.equals(NativeSearch.searchBox(screen).getValue()))) {
            filters.appliedQuery = "";
            filters.role = ROLES.get(0);
            filters.school = ALL_SCHOOLS;
            filters.roles.setValue(filters.role);
            filters.schools.setMessage(filters.school.label());
        }
        setButtonsVisible(filters, visible);
        // Vanilla can rebuild the results while the search text stays unchanged.
        if (visible && !filters.appliedQuery.isEmpty()) {
            filters.updateItems(screen);
        }
    }

    private static void setButtonsVisible(Filters filters, boolean visible) {
        filters.roles.active = filters.roles.visible = visible;
        filters.schools.active = filters.schools.visible = visible;
    }

    static boolean matches(RuneDefinition def, RuneCategory role, RuneSubcategory school) {
        return RuneRegistry.isEnabled(def.id())
                && (role == null || def.category() == role)
                && (school == null || def.subcategory() == school);
    }

    /** Map private vanilla fields by SRG names so this works in both dev and packaged clients. */
    private static final class NativeSearch {
        private static final Field TAB = ObfuscationReflectionHelper.findField(CreativeModeInventoryScreen.class, "f_98507_");
        private static final Field SEARCH = ObfuscationReflectionHelper.findField(CreativeModeInventoryScreen.class, "f_98510_");
        private static final Field SCROLL = ObfuscationReflectionHelper.findField(CreativeModeInventoryScreen.class, "f_98508_");
        private static final Method REFRESH = ObfuscationReflectionHelper.findMethod(CreativeModeInventoryScreen.class, "m_98630_");

        static boolean isEchoTab() {
            try {
                return TAB.get(null) == ModCreativeTabs.MAIN_TAB.get();
            } catch (IllegalAccessException ex) {
                throw new IllegalStateException(ex);
            }
        }

        static EditBox searchBox(CreativeModeInventoryScreen screen) {
            try {
                return (EditBox) SEARCH.get(screen);
            } catch (IllegalAccessException ex) {
                throw new IllegalStateException(ex);
            }
        }

        static void showItems(CreativeModeInventoryScreen screen, List<ItemStack> items) {
            var menu = screen.getMenu();
            if (menu.items.equals(items)) return;
            try {
                menu.items.clear();
                menu.items.addAll(items);
                SCROLL.setFloat(screen, 0.0F);
                menu.scrollTo(0.0F);
            } catch (IllegalAccessException ex) {
                throw new IllegalStateException(ex);
            }
        }

        static void setQuery(CreativeModeInventoryScreen screen, String query) {
            if (!isEchoTab()) return;
            try {
                EditBox search = searchBox(screen);
                search.setValue(query);
                search.setHighlightPos(0);
                REFRESH.invoke(screen);
            } catch (ReflectiveOperationException ex) {
                throw new IllegalStateException(ex);
            }
        }
    }

    private CreativeRuneFilters() {}
}
