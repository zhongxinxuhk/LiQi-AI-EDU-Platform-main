import json


def main():
    result = {"case": "template", "sample_count": len([2, 4, 6])}
    print(json.dumps(result, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
