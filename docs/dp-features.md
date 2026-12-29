# 京东京造 黑鲸 Ultra 智能马桶 · 京东小家小程序 全量功能 / DP 表

来源：/sdcard/Android/data/com.jd.iots/files/Godzilla/MiniApp/8A678C28EBC0A4DFD5F34D1C0B4C59EF/Resources/0.2.2_Yzny84Ja6yKyp8Dm/main.js（已拉回 /tmp/godzilla）

## 主控页 · 按钮（dpCode / 数字 DP）
| 功能 | dpCode | DP |
|---|---|---|
| 开合上盖 | flip_lid | 3 |
| 开合座圈 | flip_ring | 4 |
| 泡沫盾 | foam | 104 |
| 节电 | economize | 10 |
| 自清洁 | auto_cleaning | 140 |
| 小冲 | half_flush | 113 |
| 大冲 | full_flush | 112 |
| 臀洗 | hip_wash | 117 |
| 妇洗 | femal_wash | 118 |
| 童洗 | child_wash | 119 |
| 停止 | stop | 135 |
| 移动清洗 | oscillate_wash | 121 |
| 冷热按摩 | massage_wash | 116 |
| 脉冲洗 | pulse_wash | 120 |
| 清洗后烘干 | hip_dry | 122 |
| 暖风烘干 | dry | 123 |
| 移动烘干 | oscillate_dry | 130 |

## 主控页 · 滑条（code / 数字 id）
| 功能 | code | id |
|---|---|---|
| 座圈温度 | seat_temp | 102 |
| 清洗水温 | wash_tem | 101 |
| 清洗强度 | clean_level | 18 |
| 清洗位置 | clean_pos | 19 |
| 烘干风温 | air_temp | 103 |
| 烘干强度 | dry_level | 128 |
| 烘干位置 | dry_pos | 129 |

## 更多设置 · 开关
| 功能 | code | id |
|---|---|---|
| 提示音 | sound | 107 |
| 烘干前冲水 | dry_flush | 106 |
| 自动发泡 | auto_foam | 105 |
| 自动润圈 | pre_flush | 108 |
| 四季温感 | auto_temp | 110 |
| 光感夜灯 | light | 8 |
| 自动除臭 | deodorization | 6 |
| 旋钮灯光 | knob_light | 109 |
| 陶瓷内杀菌 | sterilize | 126 |
| 陶瓷内自洁 | ceramics_autoclean | 137 |
| 喷嘴清洗 | nozzle_clean | 9 |
| 智慧冲 | smart_flush | 139 |
| 节电 | economize2 | 141 |

## 更多设置 · 滑条 / 单选
| 功能 | code | id/值 |
|---|---|---|
| 微波感应距离 | microwave_level | 124（关档~3档） |
| 自动除臭强度 | deodorization_level | 125（关档~2档） |
| 久坐提醒 | sit_reminder | 138 |
| 离座后自动关盖冲水设置 | offseart_lid_flush | L1 不关盖不冲水 / L2 不关盖只冲水 / G1 关盖后冲水 / G2 关盖冲水后开盖（无数字id） |

## 其它无数字 id 的枚举 / 特殊项
| 功能 | code | 值 |
|---|---|---|
| 氛围灯颜色 | atmosphere_level | blue_green 青绿 / autumn_orange 秋橙 / winter_white 银白 / ice_blue 冰蓝 / close 关灯 |
| 清洗定制 | customizat_save | 一组 13 项组合（hip_wash…dry_pos） |
| 泡沫盾使用情况 | foam_test | 只读状态 |
| 前置滤芯 | filter_remind / filter_set / filter_zero | 提醒/设置/清零 |

## 只读状态
seat（是否落座）、seat_temp（座圈温度）、filter_*、foam_test 等。

总计：主控按钮 17 + 主控滑条 7 + 设置开关 13 + 设置滑条 3 + 四选一 1 + 氛围灯 1 = 42 个可控功能点（40 个有数字 DP/id）。
