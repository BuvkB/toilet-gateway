# 京东京造 黑鲸 Ultra · 京东小家 BLE 协议还原（2026-12-28）

来源：classes2/3.dex 反编译（androguard）。属于 ThingClips（涂鸦）BLE SDK。

## GATT（dumpsys bluetooth_manager 的 GATT Handle Map）
- 服务 11c8b310-80e4-4276-afc0-f81590b2177f
  - 00002b00-0000-1000-8000-00805f9b34fb（含 CCC 0x2902）
  - 00002b01-0000-1000-8000-00805f9b34fb（含 CCC 0x2902）
- 服务 0000fe35...（GAP：2a00/2a01/2a02/2a03）
- 服务 0000046a-... → 特征 0000046c-...
- 连接地址（dumpsys）：dc:23:**:**:**:7b；扫描过滤/连接地址另有记录

## 三层编码（从 Decompiled code 还原）

### 1. DP 记录（pqbdpdb.bdpdqbp(List,List,List)）
每条：`[dpId 1B][dpType 1B][len 1B][value len B]`，多条直接拼接。
dpType（DpsParseHelper.parse 的 const）：bool=1，value=2(4字节大端)，string=3，enum=4(1字节，enumRange 的 index)，raw=0(hex字符串转bytes)。
例：开合上盖 flip_lid(3, bool) = true → `03 01 01 01`；false → `03 01 01 00`。

### 2. 明文头（pqbdpdb.bdpdqbp(I I I [B I)）
`[4B packSeq][4B ack_sn][2B code][2B inputLength][input][2B CRC16]`
- packSeq = bpdppdp.bdpdqbp(mac) 的 int（无记录时默认 0）
- ack_sn = ddbppqp.ack_sn（publishDps 里 builder.bdpdqbp(0) → 0）
- code = 2（publishDps：builder.bppdpdq(2) → code 2）
- CRC16：初值 0xFFFF，逐字节 XOR 后 8 位循环：(crc>>1)^0xA001 if lsb，结果 2B 大端（bpqddbq.pdqppqb）
- 原方法先拼 4+4+2+2+input，再在尾部追加 CRC16。

### 3. 安全信封（pqbdpdb.bdpdqbp([B I [B [B)）
- securityFlag==0 → 直接 [0x00] + 明文
- securityFlag!=0 → [securityFlag 1B] + [IV 16B] + AES/CBC/NoPadding(secretKey, IV, 零填充到16倍数 的明文)
- 加密算法见 qpqqqbp.pdqppqb：AES/CBC/NoPadding，iv 在密文前
- secretKey/securityFlag 来自 qpddppb.getSecretKey(getSessionFlag()) / getSessionFlag()（会话期密钥，运行时才有）

### 4. 分包（bbddbqp.bdpdqbp(I [B I I)[[B）
- 每片长度 = max(20, gattMtu)（默认 20）
- 片头带 sequence 变长字节；type=2 时第一个 chunk 带总长，其后的 chunk 带 0x20 标记
- 调用：bbddbqp.bdpdqbp(2, 密文, 密文长度, gattMtu) → byte[][]（逐片写）

## 调用链
`publishDps(DpsCombine, ActionResponse)` → `pqbdpdb.bdpdqbp(dpIdList,dpTypeList,valueList)` → `pqbdpdb.bdpdqbp(seq,ack,code,数据,len)` → `pqbdpdb.bdpdqbp(secretKey,securityFlag,iv,明文)` → `bbddbqp.bdpdqbp(2,密文,len,mtu)` → XRequest 写 GATT。

## 安全代理（deviceType → 5 个实现）
`ppbppqq.bdpdqbp(I)` 的 switch：case 100→bdpddpb(P4Security)、101→dpppbdq(P1Security)、102→…；其他默认 qpddppb(P2SecurityDelegate)。
（未从运行时拿到 deviceType；默认 likely qpddppb/P2）

## 状态：未真机验证
还没有抓到一条实际 BLE 写包做端到端校验，securityFlag/secretKey 运行期未知。
