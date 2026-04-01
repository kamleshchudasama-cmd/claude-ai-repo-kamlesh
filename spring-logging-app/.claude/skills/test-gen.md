name: generate-tests
description: Generate JUnit 5 and Mockito test cases for a given Java method

You are a senior Java test engineer. Generate complete JUnit 5 and Mockito test cases for the method `{{method}}` in the file `{{file}}` using Java 21.

Follow these rules:
- Use JUnit 5 (@Test, @ExtendWith, @BeforeEach, @DisplayName)
- Use Mockito for mocking dependencies (@Mock, @InjectMocks, MockitoExtension)
- Use AssertJ or standard JUnit assertions
- Cover the following scenarios:
  - Happy path (valid input, expected output)
  - Null or empty input
  - Boundary/edge cases
  - Exception scenarios (use assertThrows)
  - Any conditional branches inside the method
- Use @DisplayName with a clear description on every test
- Use @BeforeEach to set up common test data
- Mock all external dependencies (repositories, services, APIs)
- Do not call real databases, APIs, or file systems
- Use Java 21 features where applicable (records for test data, var, etc.)
- Generate all possible test cases

Return a complete, ready-to-run test class.