package io.github.stone.sesame.util.idMap;

import com.fasterxml.jackson.core.type.TypeReference;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.stone.sesame.data.AccountSwitchConfig;
import io.github.stone.sesame.entity.UserEntity;
import io.github.stone.sesame.util.FileUtil;
import io.github.stone.sesame.util.JsonUtil;

/**
 * 好友并集（自 ST 20572 移植，GR 适配版）：读取每个账号的 friend.json 并合并。
 */
public final class AccountFriendMerge {

    private static final String TAG = "AccountFriendMerge";
    private static final TypeReference<Map<String, UserEntity.UserDto>> TYPE =
            new TypeReference<Map<String, UserEntity.UserDto>>() {
            };

    private AccountFriendMerge() {
    }

    public static Map<String, UserEntity> loadAccountMap(String uid) {
        Map<String, UserEntity> result = new LinkedHashMap<>();
        if (uid == null || uid.isEmpty()) {
            return result;
        }
        try {
            String body = FileUtil.readFromFile(FileUtil.getFriendIdMapFile(uid));
            if (body == null || body.isEmpty()) {
                return result;
            }
            Map<String, UserEntity.UserDto> map = JsonUtil.parseObject(body, TYPE);
            if (map != null) {
                for (UserEntity.UserDto dto : map.values()) {
                    if (dto == null || dto.getUserId() == null || dto.getUserId().isEmpty()) {
                        continue;
                    }
                    result.put(dto.getUserId(), dto.toEntity());
                }
            }
        } catch (Throwable ignored) {
        }
        return result;
    }

    public static Map<String, UserEntity> loadMergedMap() {
        Map<String, UserEntity> merged = new LinkedHashMap<>();
        try {
            List<String> uids = new ArrayList<>();
            for (AccountSwitchConfig.Account account : AccountSwitchConfig.read().getAccountSwitchAccounts()) {
                if (account != null && account.getUid() != null && !account.getUid().isEmpty()) {
                    uids.add(account.getUid());
                }
            }
            for (String uid : uids) {
                for (Map.Entry<String, UserEntity> entry : loadAccountMap(uid).entrySet()) {
                    UserEntity existing = merged.get(entry.getKey());
                    if (existing == null) {
                        merged.put(entry.getKey(), entry.getValue());
                        continue;
                    }
                    UserEntity incoming = entry.getValue();
                    if (incoming != null
                            && (existing.getFullName() == null || existing.getFullName().isEmpty())
                            && incoming.getFullName() != null && !incoming.getFullName().isEmpty()) {
                        merged.put(entry.getKey(), incoming);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return merged;
    }

    public static List<UserEntity> loadMerged() {
        return new ArrayList<>(loadMergedMap().values());
    }

    public static int getAccountCount() {
        try {
            return AccountSwitchConfig.read().getAccountSwitchAccounts().size();
        } catch (Throwable t) {
            return 0;
        }
    }
}
