package com.toiletbridge;

public final class DpTable {
    public static final int T_RAW = 0, T_BOOL = 1, T_VALUE = 2, T_STRING = 3, T_ENUM = 4;
    public static class Item {
        public final int id; public final String code; public final String name; public final int type;
        public final String[] range; public final String group; public final String hint;
        public Item(int id, String code, String name, int type, String[] range, String group, String hint) {
            this.id=id; this.code=code; this.name=name; this.type=type; this.range=range; this.group=group; this.hint=hint;
        }
        public int enumIndex(String v) {
            if (range == null || range.length == 0) {
                try { return Integer.parseInt(v); } catch (Exception e) { return 0; }
            }
            for (int i=0;i<range.length;i++) if (range[i].equalsIgnoreCase(v)) return i;
            try {
                int n = Integer.parseInt(v);
                if (n >= 0 && n < range.length) return n;
            } catch (Exception e) {}
            return 0;
        }
        public String enumLabel(int idx) {
            if (range != null && idx >= 0 && idx < range.length) return range[idx];
            return String.valueOf(idx);
        }
    }
    private static String[] r(String... s){ return s; }

    public static final Item[] ITEMS = {
        new Item(3,"flip_lid","开合上盖",T_BOOL,null,"quick","上盖"),
        new Item(4,"flip_ring","开合座圈",T_BOOL,null,"quick","座圈"),
        new Item(112,"full_flush","大冲",T_BOOL,null,"quick","大冲"),
        new Item(113,"half_flush","小冲",T_BOOL,null,"quick","小冲"),

        new Item(117,"hip_wash","臀洗",T_BOOL,null,"wash",""),
        new Item(118,"femal_wash","妇洗",T_BOOL,null,"wash",""),
        new Item(119,"child_wash","童洗",T_BOOL,null,"wash",""),
        new Item(135,"stop","停止",T_BOOL,null,"wash","停止"),
        new Item(121,"oscillate_wash","移动清洗",T_BOOL,null,"wash",""),
        new Item(116,"massage_wash","冷热按摩",T_BOOL,null,"wash",""),
        new Item(120,"pulse_wash","脉冲洗",T_BOOL,null,"wash",""),
        new Item(122,"hip_dry","清洗后烘干",T_BOOL,null,"wash",""),
        new Item(130,"oscillate_dry","移动烘干",T_BOOL,null,"wash",""),
        new Item(123,"dry","暖风烘干",T_BOOL,null,"wash",""),
        new Item(104,"foam","泡沫盾",T_BOOL,null,"wash",""),

        new Item(102,"seat_temp","座圈温度",T_ENUM,r("close","30","32","34","36","38"),"level","℃"),
        new Item(101,"wash_tem","清洗水温",T_ENUM,r("close","level1","level2","level3","level4","level5"),"level","档"),
        new Item(18,"clean_level","清洗强度",T_ENUM,r("level_1","level_2","level_3"),"level","档"),
        new Item(19,"clean_pos","清洗位置",T_ENUM,r("pos_1","pos_2","pos_3","pos_4","pos_5"),"level","档"),
        new Item(103,"air_temp","烘干风温",T_ENUM,r("close","level1","level2","level3","level4","level5"),"level","档"),
        new Item(128,"dry_level","烘干强度",T_ENUM,r("level1","level2","level3"),"level","档"),
        new Item(129,"dry_pos","烘干位置",T_ENUM,r("pos1","pos2","pos3"),"level","档"),

        new Item(127,"atmosphere_level","氛围灯颜色",T_ENUM,r("blue_green","autumn_orange","winter_white","ice_blue","close"),"light","颜色"),
        new Item(8,"light","光感夜灯",T_BOOL,null,"set","夜灯"),
        new Item(10,"economize","节电",T_BOOL,null,"set",""),
        new Item(6,"deodorization","自动除臭",T_BOOL,null,"set",""),
        new Item(107,"sound","提示音",T_BOOL,null,"set",""),
        new Item(106,"dry_flush","烘干前冲水",T_BOOL,null,"set",""),
        new Item(105,"auto_foam","自动发泡",T_BOOL,null,"set",""),
        new Item(108,"pre_flush","自动润圈",T_BOOL,null,"set",""),
        new Item(110,"auto_temp","四季温感",T_BOOL,null,"set",""),
        new Item(109,"knob_light","旋钮灯光",T_BOOL,null,"set",""),
        new Item(126,"sterilize","陶瓷内杀菌",T_BOOL,null,"set",""),
        new Item(137,"ceramics_autoclean","陶瓷内自洁",T_BOOL,null,"set",""),
        new Item(9,"nozzle_clean","喷嘴清洗",T_BOOL,null,"set",""),
        new Item(140,"auto_cleaning","自清洁",T_BOOL,null,"set",""),
        new Item(139,"smart_flush","智慧冲",T_BOOL,null,"set",""),
        new Item(111,"offseart_lid_flush","离座关盖冲水",T_ENUM,r("L1","L2","G1","G2"),"set","模式"),
        new Item(124,"microwave_level","微波感应距离",T_ENUM,r("close","level1","level2","level3"),"set",""),
        new Item(125,"deodorization_level","自动除臭强度",T_ENUM,r("close","level1","level2"),"set",""),

        new Item(114,"seat","是否落座",T_BOOL,null,"status","只读"),
        new Item(133,"foam_test","泡沫盾状态",T_BOOL,null,"status","只读"),
        new Item(131,"filter_remind","滤芯提醒",T_ENUM,r("0months","3months","5months"),"status","只读"),
        new Item(132,"filter_zero","滤芯清零",T_VALUE,null,"status","只读")
    };

    public static String byNameCode(String nameOrCode) { return nameOrCode; }
    public static Item byId(int id) { for (Item i : ITEMS) if (i.id == id) return i; return null; }
    public static String nameById(int id) { Item it = byId(id); return it != null ? it.name : null; }
    public static Item byName(String n) {
        if (n == null) return null;
        for (Item i : ITEMS) if (i.name.equals(n) || i.code.equalsIgnoreCase(n)) return i;
        return null;
    }
}