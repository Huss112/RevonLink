package me.revon.link;

import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.model.user.User;
import net.luckperms.api.node.NodeType;
import net.luckperms.api.node.types.InheritanceNode;

import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

final class Lp {
  static final class State {
    boolean perm, temp;
    long exp;
  }

  static boolean group(String g) {
    return LuckPermsProvider.get().getGroupManager().getGroup(g.toLowerCase(Locale.ROOT)) != null;
  }

  static UUID uuid(String name) throws Exception {
    return LuckPermsProvider.get().getUserManager().lookupUniqueId(name).get(10, TimeUnit.SECONDS);
  }

  static State state(UUID id, String g) throws Exception {
    User u = LuckPermsProvider.get().getUserManager().loadUser(id).get(10, TimeUnit.SECONDS);
    State s = new State();
    for (InheritanceNode n : u.getNodes(NodeType.INHERITANCE)) {
      if (!n.getValue() || n.hasExpired() || !n.getGroupName().equalsIgnoreCase(g)) continue;
      if (n.hasExpiry()) {
        s.temp = true;
        s.exp = n.getExpiry().getEpochSecond();
      } else {
        s.perm = true;
      }
    }
    return s;
  }
}
