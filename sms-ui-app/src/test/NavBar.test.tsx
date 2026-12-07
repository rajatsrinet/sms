import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { describe, expect, it, vi } from 'vitest';
import { AuthContext, buildAuthState, type SmsUser } from '../auth/AuthContext';
import NavBar from '../components/NavBar';

// the switcher loads schools from the API; not needed for these tests
vi.mock('../api/useSchools', () => ({ useSchools: () => ({ schools: [], failed: false, nameOf: (id: string) => id }) }));

function renderNav(user: SmsUser | undefined) {
  render(
    <AuthContext.Provider value={buildAuthState(user)}>
      <MemoryRouter>
        <NavBar />
      </MemoryRouter>
    </AuthContext.Provider>,
  );
}

const person = (role: SmsUser['role'], schoolId: string | undefined = 'c'): SmsUser => ({
  userId: 'u',
  name: 'Anita Sharma',
  email: 'anita@x.com',
  role,
  subscriptionId: 's',
  schoolId,
});

describe('NavBar', () => {
  it('offers sign in when signed out', () => {
    renderNav(undefined);
    expect(screen.getByRole('button', { name: 'Sign in' })).toBeInTheDocument();
    expect(screen.getByText('Contact Us')).toBeInTheDocument();
    expect(screen.queryByText('Home')).not.toBeInTheDocument();
  });

  it('shows a teacher the student list but no registration', () => {
    renderNav(person('TEACHER'));
    expect(screen.getByText('Anita Sharma')).toBeInTheDocument();
    expect(screen.getByText('TEACHER')).toBeInTheDocument();
    expect(screen.queryByText('Registration')).not.toBeInTheDocument();
    expect(screen.getByText('Show Details')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Sign out' })).toBeInTheDocument();
  });

  it('shows the school switcher only to subscription admins', () => {
    renderNav(person('SUBSCRIPTION_ADMIN', undefined));
    expect(screen.getByRole('combobox', { name: 'School' })).toBeInTheDocument();
  });

  it('shows no school switcher to a school admin', () => {
    renderNav(person('ADMIN'));
    expect(screen.queryByRole('combobox', { name: 'School' })).not.toBeInTheDocument();
  });
});
