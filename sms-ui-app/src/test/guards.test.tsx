import { render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { describe, expect, it } from 'vitest';
import { AuthContext, buildAuthState, type SmsUser } from '../auth/AuthContext';
import { P } from '../auth/permissions';
import RequirePermission from '../auth/RequirePermission';

const user = (role: SmsUser['role']): SmsUser => ({
  userId: 'u',
  name: 'Test User',
  email: 'u@x.com',
  role,
  subscriptionId: 's',
  schoolId: 'c',
});

function renderPage(role: SmsUser['role']) {
  render(
    <AuthContext.Provider value={buildAuthState(user(role))}>
      <MemoryRouter initialEntries={['/student/display']}>
        <Routes>
          <Route element={<RequirePermission any={[P.VIEW_STUDENTS]} />}>
            <Route path="/student/display" element={<p>the student list</p>} />
          </Route>
        </Routes>
      </MemoryRouter>
    </AuthContext.Provider>,
  );
}

describe('RequirePermission', () => {
  it('shows the page to a teacher', () => {
    renderPage('TEACHER');
    expect(screen.getByText('the student list')).toBeInTheDocument();
  });

  it('shows "Not allowed" to a student', () => {
    renderPage('STUDENT');
    expect(screen.queryByText('the student list')).not.toBeInTheDocument();
    expect(screen.getByRole('alert')).toHaveTextContent('Not allowed');
  });
});
