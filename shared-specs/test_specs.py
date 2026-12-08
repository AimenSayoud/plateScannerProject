import validate_specs


def test_specs_validate():
    assert validate_specs.main() == 0
