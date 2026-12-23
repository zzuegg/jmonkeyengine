import Common.ShaderLib.Visibility;

// Turns the numbers of meshlets into arguments for the next indirect commands.

RWStructuredBuffer<uint> m_Arguments;

void setGroups(uint address, uint groups) {
    uint3 rows = groupRows(groups);
    m_Arguments[address] = rows.x;
    m_Arguments[address + 1] = rows.y;
    m_Arguments[address + 2] = rows.z;
}

[shader("compute")]
[numthreads(1, 1, 1)]
void main() {
    uint visible = m_Arguments[COUNT_VISIBLE];
#ifdef RETEST
    setGroups(ARGS_TRIANGLES + 3, visible - m_Arguments[COUNT_FIRST_ROUND]);
    m_Arguments[ARGS_DRAW + DRAW_SIZE + DRAW_FIRST_INDEX] = m_Arguments[ARGS_DRAW + DRAW_INDEX_COUNT];
#else
    setGroups(ARGS_TRIANGLES, visible);
    setGroups(ARGS_RETEST, (m_Arguments[COUNT_HIDDEN] + 63) / 64);
    m_Arguments[COUNT_FIRST_ROUND] = visible;
#endif
}
