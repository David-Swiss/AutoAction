"""Local receding-horizon A* navigation over observed Minecraft blocks."""
from heapq import heappop, heappush
from math import hypot


def _block_map(state):
    blocks = {}
    for block in state.get("nearbyBlocks", []):
        if not isinstance(block, dict):
            continue
        try:
            pos = (int(block["dx"]), int(block["dy"]), int(block["dz"]))
        except (KeyError, TypeError, ValueError):
            continue
        blocks[pos] = block
    return blocks


def _walkable(blocks, x, y, z):
    feet = blocks.get((x, y, z))
    head = blocks.get((x, y + 1, z))
    floor = blocks.get((x, y - 1, z))
    if feet is None or head is None or floor is None:
        return False
    if feet.get("solid") or head.get("solid"):
        return False
    # The supporting block is part of the hazard check too: a solid magma block,
    # campfire-like hazard, or fluidlogged support must not be treated as safe ground.
    if (feet.get("fluid") or head.get("fluid") or floor.get("fluid")
            or feet.get("hazard") or head.get("hazard") or floor.get("hazard")):
        return False
    return bool(floor.get("solid"))


def plan_local_path(state, goal, max_nodes=1800):
    """Return a safe local path toward a world-space goal, or [] if unknown/blocked.

    The map is intentionally treated as incomplete: missing block observations are
    obstacles. The planner selects a reachable frontier closer to the requested goal,
    then replans from the next observation.
    """
    if not isinstance(state, dict) or not isinstance(goal, (tuple, list)) or len(goal) != 3:
        return []
    try:
        gx = float(goal[0]) - float(state["x"])
        gz = float(goal[2]) - float(state["z"])
    except (KeyError, TypeError, ValueError):
        return []
    if hypot(gx, gz) < 0.8:
        return []

    blocks = _block_map(state)
    start = (0, 0, 0)
    goal_distance = hypot(gx, gz)
    if not blocks:
        return []

    # A* explores the locally observed area. It cannot assume anything beyond it.
    frontier = []
    heappush(frontier, (0.0, 0.0, start))
    came_from = {}
    cost = {start: 0.0}
    best = None
    best_score = goal_distance
    expanded = 0

    while frontier and expanded < max_nodes:
        _, current_cost, current = heappop(frontier)
        if current_cost != cost.get(current):
            continue
        expanded += 1
        x, y, z = current
        remaining = hypot(gx - x, gz - z)
        score = remaining + current_cost * 0.08
        if current != start and remaining < goal_distance - 0.35 and score < best_score:
            best = current
            best_score = score

        for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1),
                       (1, 1), (1, -1), (-1, 1), (-1, -1)):
            nx, nz = x + dx, z + dz
            if abs(nx) > 8 or abs(nz) > 8:
                continue
            for ny in (y, y + 1, y - 1):
                nxt = (nx, ny, nz)
                if not _walkable(blocks, nx, ny, nz):
                    continue
                if dx and dz:
                    if not (_walkable(blocks, x + dx, y, z)
                            and _walkable(blocks, x, y, z + dz)):
                        continue
                step_cost = 1.4142 if dx and dz else 1.0
                step_cost += abs(ny - y) * 0.65
                new_cost = current_cost + step_cost
                if new_cost >= cost.get(nxt, float("inf")):
                    continue
                cost[nxt] = new_cost
                came_from[nxt] = current
                heuristic = hypot(gx - nx, gz - nz)
                heappush(frontier, (new_cost + heuristic, new_cost, nxt))

    if best is None:
        return []
    path = [best]
    while path[-1] != start:
        parent = came_from.get(path[-1])
        if parent is None:
            return []
        path.append(parent)
    path.reverse()
    return path


def keys_for_step(state, step):
    """Translate a world-relative path step into yaw-relative movement keys."""
    try:
        dx, _, dz = step
        yaw = float(state.get("yaw", 0.0))
    except (TypeError, ValueError):
        return []
    from math import cos, radians, sin
    angle = radians(yaw)
    forward_x, forward_z = -sin(angle), cos(angle)
    right_x, right_z = cos(angle), sin(angle)
    forward = dx * forward_x + dz * forward_z
    right = dx * right_x + dz * right_z
    keys = []
    if forward > 0.25:
        keys.append("forward")
    elif forward < -0.25:
        keys.append("back")
    if right > 0.25:
        keys.append("right")
    elif right < -0.25:
        keys.append("left")
    if step[1] > 0:
        keys.append("jump")
    return keys
