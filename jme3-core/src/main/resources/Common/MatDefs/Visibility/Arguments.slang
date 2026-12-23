import Common.ShaderLib.Visibility;

// Turns the numbers of meshlets into arguments for the next indirect commands.

RWStructuredBuffer<uint> m_Arguments;

void setGroups(uint address, uint groups) {
    uint3 rows = groupRows(groups);
    m_Arguments[address] = rows.x;
    m_Arguments[address + 1] = rows.y;
    m_Arguments[address + 2] = rows.z;
}

/** Lets the draw of the second round start where the one of the first round ends. */
void placeSecondDraw(uint draw) {
    m_Arguments[draw + DRAW_SIZE + DRAW_FIRST_INDEX] =
            m_Arguments[draw + DRAW_FIRST_INDEX] + m_Arguments[draw + DRAW_INDEX_COUNT];
}

[shader("compute")]
[numthreads(1, 1, 1)]
void main() {
#ifdef MESH_SHADERS
    uint2 found = uint2(m_Arguments[COUNT_VISIBLE], m_Arguments[COUNT_VISIBLE_MASKED]);
#ifdef RETEST
    setGroups(ARGS_MESH + 6, found.x - m_Arguments[COUNT_FIRST_ROUND]);
    setGroups(ARGS_MESH + 9, found.y - m_Arguments[COUNT_FIRST_ROUND_MASKED]);
#else
    setGroups(ARGS_MESH, found.x);
    setGroups(ARGS_MESH + 3, found.y);
    setGroups(ARGS_RETEST, (m_Arguments[COUNT_HIDDEN] + 63) / 64);
    m_Arguments[COUNT_FIRST_ROUND] = found.x;
    m_Arguments[COUNT_FIRST_ROUND_MASKED] = found.y;
#endif
#else
    uint visible = m_Arguments[COUNT_VISIBLE];
#ifdef RETEST
    setGroups(ARGS_TRIANGLES + 3, visible - m_Arguments[COUNT_FIRST_ROUND]);
    placeSecondDraw(ARGS_DRAW);
    placeSecondDraw(ARGS_DRAW_MASKED);
#else
    setGroups(ARGS_TRIANGLES, visible);
    setGroups(ARGS_RETEST, (m_Arguments[COUNT_HIDDEN] + 63) / 64);
    m_Arguments[COUNT_FIRST_ROUND] = visible;
#endif
#endif
}
