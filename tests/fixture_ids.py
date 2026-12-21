"""Print one synthetic, Luhn-compatible local test ID per province. No supplied IDs."""
def luhn(value):
    return sum(int(n) if i % 2 == 0 else int(n) * 2 - 9 if int(n) * 2 > 9 else int(n) * 2 for i, n in enumerate(value[::-1])) % 10 == 0
for index, province in [(1,"Ballotia"),(26,"Liberia"),(51,"Votara"),(76,"Franchisia")]:
    prefix=f"9900{index:08d}"
    print(province+": "+next(prefix+str(i) for i in range(10) if luhn(prefix+str(i))))
print("Analyst: 90000001 (use the password you configured in DEMO_ANALYST_PASSWORD)")
