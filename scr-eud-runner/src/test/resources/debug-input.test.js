function scoreAfter(value) {
    const result = value + 2;
    return result;
}

function* test(t) {
    const score = scoreAfter(3);
    yield t.key("A", 4);
    yield t.wait(6);
    t.expect(score).toBe(5);
}
